package com.traductor.camara.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.traductor.camara.camera.CameraOptics
import com.traductor.camara.language.Language
import com.traductor.camara.language.LanguagePreferences
import com.traductor.camara.model.CaptureMode
import com.traductor.camara.model.Detection
import com.traductor.camara.model.MotionNow
import com.traductor.camara.model.PhotoPhrase
import com.traductor.camara.model.PhotoState
import com.traductor.camara.model.TrackedText
import com.traductor.camara.motion.DeviceOrientation
import com.traductor.camara.motion.MotionSensor
import com.traductor.camara.settings.AppSettings
import com.traductor.camara.settings.OrientationMode
import com.traductor.camara.settings.SettingsRepository
import com.traductor.camara.tracking.TextTracker
import com.traductor.camara.translation.LineSplitter
import com.traductor.camara.translation.TranslationManager
import com.traductor.camara.vision.PhotoReader
import com.traductor.camara.vision.RecognizerFactory
import com.traductor.camara.vision.TextAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class UiState(
    val source: Language,
    val target: Language,
    val mode: CaptureMode = CaptureMode.LIVE,
    val ready: Boolean = false,
    val paused: Boolean = false,
    val torchOn: Boolean = false,
    val status: String? = null,
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = LanguagePreferences(application)
    private val settingsRepository = SettingsRepository(application)
    val settings: StateFlow<AppSettings> = settingsRepository.settings

    /** Hilo dedicado al análisis de fotogramas (no bloquea la pantalla). */
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    /** Giroscopio: mueve las traducciones junto con la imagen entre lecturas del OCR. */
    private val motion = MotionSensor(application)

    /** Cómo se sostiene el teléfono: decide si la foto sale vertical u horizontal. */
    private val orientation = DeviceOrientation(application)
    val deviceOrientation: StateFlow<Int> = orientation.degrees

    /** Rotación con la que se tomará la foto (según cómo se sostiene el teléfono). */
    val photoSurfaceRotation: Int get() = orientation.surfaceRotation

    private val tracker = TextTracker()
    private val translations = TranslationManager(viewModelScope, onTranslated = ::publishTracks)
    val analyzer = TextAnalyzer(
        executor = analysisExecutor,
        optics = CameraOptics.readBackCamera(application),
        onFrame = ::onFrame,
    )

    private val _ui = MutableStateFlow(UiState(preferences.source, preferences.target))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _tracks = MutableStateFlow<List<TrackedText>>(emptyList())
    val tracks: StateFlow<List<TrackedText>> = _tracks.asStateFlow()

    private val _photo = MutableStateFlow<PhotoState>(PhotoState.None)
    val photo: StateFlow<PhotoState> = _photo.asStateFlow()

    private var setupJob: Job? = null
    private var photoJob: Job? = null

    init {
        settings.value.let { translations.setFilters(it.skipBrands, it.skipTargetLanguage) }
        applyLanguages(_ui.value.source, _ui.value.target)
    }

    // ---------- Idiomas ----------

    fun selectSource(language: Language) {
        val state = _ui.value
        when (language) {
            state.source -> Unit
            state.target -> swap()
            else -> applyLanguages(language, state.target)
        }
    }

    fun selectTarget(language: Language) {
        val state = _ui.value
        when (language) {
            state.target -> Unit
            state.source -> swap()
            else -> applyLanguages(state.source, language)
        }
    }

    fun swap() {
        val state = _ui.value
        if (state.target.canBeSource) applyLanguages(state.target, state.source)
    }

    // ---------- Controles ----------

    fun togglePause() {
        _ui.update { it.copy(paused = !it.paused) }
        clearTracks()
    }

    fun toggleTorch() {
        _ui.update { it.copy(torchOn = !it.torchOn) }
    }

    fun setMode(mode: CaptureMode) {
        if (_ui.value.mode == mode) return
        _ui.update { it.copy(mode = mode, paused = false) }
        clearTracks()
    }

    /** Automática → Vertical → Horizontal → Automática. Devuelve la nueva orientación. */
    fun cycleOrientation(): OrientationMode {
        val modes = OrientationMode.entries
        val next = modes[(settings.value.orientation.ordinal + 1) % modes.size]
        updateSettings { it.copy(orientation = next) }
        return next
    }

    // ---------- Modo Foto ----------

    /**
     * Procesa la foto recién tomada: lectura precisa del texto y traducción frase por frase.
     * La foto solo vive en memoria hasta que se cierra el resultado.
     */
    fun processPhoto(bitmap: Bitmap?) {
        if (bitmap == null) {
            _photo.value = PhotoState.Failed(null, "No se pudo tomar la foto. Inténtalo de nuevo.")
            return
        }
        val source = _ui.value.source
        val script = source.script ?: return
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            _photo.value = PhotoState.Working(bitmap, "Leyendo el texto con precisión…")
            val recognizer = RecognizerFactory.create(script)
            try {
                val read = PhotoReader.read(bitmap, recognizer, source.lineSeparator)
                val phrases = read.mapIndexed { index, (text, lines) -> PhotoPhrase(index, text, lines) }
                if (phrases.isEmpty()) {
                    _photo.value = PhotoState.Failed(
                        bitmap,
                        "No se encontró texto en ${source.name.lowercase()}. Acércate o mejora la luz.",
                    )
                    return@launch
                }
                _photo.value = PhotoState.Ready(bitmap, phrases)
                phrases.forEach { translatePhrase(it.id, it.original, applyFilters = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Traductor", "Fallo al leer la foto", e)
                _photo.value = PhotoState.Failed(bitmap, "No se pudo leer el texto de la foto.")
            } finally {
                recognizer.close()
            }
        }
    }

    /** El usuario corrigió a mano el texto leído de una frase: se vuelve a traducir. */
    fun correctPhrase(id: Int, newText: String) {
        val text = newText.trim()
        if (text.isEmpty()) return
        updatePhrase(id) { it.copy(original = text, translation = null, pieces = emptyList(), corrected = true) }
        viewModelScope.launch { translatePhrase(id, text, applyFilters = false) }
    }

    fun closePhoto() {
        photoJob?.cancel()
        photoJob = null
        _photo.value = PhotoState.None
    }

    private suspend fun translatePhrase(id: Int, text: String, applyFilters: Boolean) {
        val translation = try {
            translations.translateCarefully(text, applyFilters)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Traductor", "Fallo al traducir", e)
            TranslationManager.SKIP
        }
        val byCharacters = _ui.value.target.lineSeparator.isEmpty()
        updatePhrase(id) { phrase ->
            if (phrase.original != text) return@updatePhrase phrase // se corrigió mientras tanto
            val pieces = if (translation.isEmpty()) emptyList() else LineSplitter.split(
                translation,
                phrase.lines.map { it.text.length.coerceAtLeast(1) },
                byCharacters,
            )
            phrase.copy(translation = translation, pieces = pieces)
        }
    }

    private fun updatePhrase(id: Int, transform: (PhotoPhrase) -> PhotoPhrase) {
        _photo.update { state ->
            if (state !is PhotoState.Ready) return@update state
            state.copy(phrases = state.phrases.map { if (it.id == id) transform(it) else it })
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = settings.value
        settingsRepository.update(transform)
        val after = settings.value
        if (before.skipBrands != after.skipBrands || before.skipTargetLanguage != after.skipTargetLanguage) {
            translations.setFilters(after.skipBrands, after.skipTargetLanguage)
            clearTracks()
        }
    }

    /** Traducciones visibles, de arriba a abajo, para copiarlas. */
    fun visibleTranslations(): String = _tracks.value
        .filter { !it.translation.isNullOrEmpty() }
        .sortedWith(compareBy({ (it.centerY / 40f).toInt() }, { it.centerX }))
        .joinToString("\n") { it.translation.orEmpty() }

    // ---------- Movimiento y ciclo de vida ----------

    /** Movimiento actual del teléfono con la ganancia aprendida, para dibujar cada cuadro. */
    fun currentMotion(): MotionNow {
        val (offsetX, offsetY) = motion.offsetNow()
        return MotionNow(offsetX, offsetY, tracker.calibrator.gainX, tracker.calibrator.gainY)
    }

    /** La pantalla giró: los ejes del giroscopio cambian y hay que recalibrar. */
    fun setDisplayRotation(rotation: Int) {
        if (motion.displayRotation == rotation) return
        motion.displayRotation = rotation
        tracker.calibrator.reset()
        clearTracks()
    }

    /** La cámara está visible: empezar a medir el movimiento. */
    fun onCameraVisible() {
        motion.start()
        orientation.start(motion.displayRotation)
    }

    /** El zoom de la cámara cambió: el giroscopio debe mover las cajas en proporción. */
    fun setZoomRatio(ratio: Float) {
        analyzer.zoomRatio = ratio
    }

    /** La app pasó a segundo plano: dejar de medir, apagar la linterna y descartar las traducciones. */
    fun onCameraHidden() {
        motion.stop()
        orientation.stop()
        _ui.update { it.copy(torchOn = false) }
        clearTracks()
    }

    private fun applyLanguages(source: Language, target: Language) {
        val script = source.script ?: return
        preferences.source = source
        preferences.target = target
        clearTracks()
        analyzer.setRecognizer(RecognizerFactory.create(script), source.lineSeparator)

        _ui.update {
            it.copy(
                source = source,
                target = target,
                ready = false,
                status = "Preparando ${source.name} → ${target.name}…",
            )
        }

        setupJob?.cancel()
        setupJob = viewModelScope.launch {
            try {
                translations.setLanguages(source, target)
                _ui.update { it.copy(ready = true, status = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(status = "No se pudo descargar el idioma. Revisa tu conexión.")
                }
            }
        }
    }

    /** Se llama desde el hilo de análisis con cada fotograma procesado. */
    private fun onFrame(detections: List<Detection>, frameTimeNs: Long, focalPx: Float) {
        val state = _ui.value
        if (!state.ready || state.paused || state.mode != CaptureMode.LIVE) return
        if (focalPx > 0f) motion.focalPx = focalPx
        val (offsetX, offsetY) = motion.offsetAt(frameTimeNs)
        tracker.update(detections, offsetX, offsetY)
        Log.d(
            "Traductor",
            "Ganancia giroscopio x=%.2f y=%.2f, renglones=%d".format(
                tracker.calibrator.gainX, tracker.calibrator.gainY, detections.size,
            ),
        )
        Log.d("TraductorFrases", "leido=" + detections.map { it.phrase }.distinct() + " mostrado=" + tracker.shownPhrases())
        tracker.phrases().forEach(translations::request)
        publishTracks()
    }

    private fun publishTracks() {
        if (_ui.value.paused) return
        _tracks.value = tracker.snapshot(
            translationOf = translations::cached,
            splitByCharacters = _ui.value.target.lineSeparator.isEmpty(),
        )
    }

    private fun clearTracks() {
        tracker.clear()
        _tracks.value = emptyList()
    }

    override fun onCleared() {
        motion.stop()
        analyzer.close()
        analysisExecutor.shutdown()
        translations.close()
    }
}
