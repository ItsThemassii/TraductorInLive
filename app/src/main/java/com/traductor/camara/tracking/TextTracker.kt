package com.traductor.camara.tracking

import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import com.traductor.camara.model.Detection
import com.traductor.camara.model.TrackedText
import com.traductor.camara.translation.LineSplitter
import com.traductor.camara.translation.TranslationManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Sigue cada renglón entre lecturas del OCR y mantiene su cuadro estable.
 *
 * Algoritmo por cada lectura del OCR:
 * 1. Predice dónde debería estar cada renglón conocido usando el giroscopio
 *    (ancla + ganancia × giro desde el ancla).
 * 2. Empareja cada renglón detectado con el conocido más cercano y parecido.
 * 3. Estabiliza: si la diferencia entre predicción y detección es pequeña (temblor del OCR),
 *    el cuadro casi no se mueve; si es grande (el texto se movió de verdad), lo sigue.
 * 4. Usa la diferencia observada vs. predicha para autocalibrar el giroscopio ([GainCalibrator]).
 * 5. Elimina cuadros viejos que se superponen con uno recién visto (evita cuadros fantasma)
 *    y los que el OCR deja de ver varias lecturas seguidas.
 */
class TextTracker {

    private class Track(
        val id: Long,
        var text: String,
        var phrase: String,
        var lineIndex: Int,
        var lineWeights: List<Int>,
        var anchorX: Float,
        var anchorY: Float,
        var anchorOffsetX: Float,
        var anchorOffsetY: Float,
        var width: Float,
        var height: Float,
        var angle: Float,
        var background: Int,
        var foreground: Int,
        // Última detección sin suavizar, para calibrar el giroscopio
        var observedX: Float,
        var observedY: Float,
        var observedOffsetX: Float,
        var observedOffsetY: Float,
    ) {
        var missedFrames = 0
        var hits = 1
        var candidateText: String? = null
        var candidateHits = 0
        var lastTranslation: String? = null

        // Frase que este renglón está mostrando (fija hasta que otra se confirme varias veces)
        var shownPhrase: String? = null
        var shownWeights: List<Int> = emptyList()
        var shownIndex = 0
        var pendingPhrase: String? = null
        var pendingCount = 0
    }

    val calibrator = GainCalibrator()
    private val stabilizer = PhraseStabilizer()

    private val tracks = mutableListOf<Track>()
    private var nextId = 0L

    /**
     * @param offsetX desplazamiento acumulado del giroscopio (sin ganancia) en el momento del fotograma
     * @param offsetY ídem en vertical
     */
    @Synchronized
    fun update(detections: List<Detection>, offsetX: Float, offsetY: Float) {
        // Votación de lecturas: cada frase distinta de este fotograma suma un voto
        stabilizer.beginFrame()
        detections.distinctBy { it.phrase }.forEach { stabilizer.observe(it.phrase, it.lineWeights) }

        val unmatched = tracks.toMutableList()

        for (detection in detections.sortedByDescending { it.width * it.height }) {
            val match = unmatched
                .filter { isSameText(it, detection, offsetX, offsetY) }
                .minByOrNull { distance(it, detection, offsetX, offsetY) }

            if (match == null) {
                tracks += newTrack(detection, offsetX, offsetY)
            } else {
                follow(match, detection, offsetX, offsetY)
                unmatched -= match
            }
        }

        unmatched.forEach { it.missedFrames++ }
        tracks.filter { it.missedFrames == 0 }.forEach(::refreshShownPhrase)
        removeGhosts(offsetX, offsetY)
        tracks.removeAll { it.missedFrames > MAX_MISSED_FRAMES }
    }

    @Synchronized
    fun clear() {
        tracks.clear()
        stabilizer.clear()
    }

    /** Frases a traducir: la que muestra cada renglón y la que podría reemplazarla (para tenerla lista). */
    @Synchronized
    fun phrases(): Set<String> = buildSet {
        tracks.forEach { track ->
            track.shownPhrase?.let(::add)
            track.pendingPhrase?.let(::add)
        }
    }

    /** Frases mostradas ahora (para diagnóstico). */
    @Synchronized
    fun shownPhrases(): Set<String> = tracks.mapNotNullTo(HashSet()) { it.shownPhrase }

    /**
     * Mantiene fija la frase que muestra el renglón. Solo cambia si la lectura estable
     * apunta a otra frase en [SWITCH_FRAMES] lecturas seguidas: un fotograma en que el OCR
     * corta o divide distinto la frase ya no cambia la traducción.
     */
    private fun refreshShownPhrase(track: Track) {
        val (stable, weights) = stablePhrase(track)
        when {
            track.shownPhrase == null -> show(track, stable, weights)
            stable == track.shownPhrase -> {
                track.pendingPhrase = null
                track.pendingCount = 0
            }
            else -> {
                if (stable == track.pendingPhrase) track.pendingCount++ else {
                    track.pendingPhrase = stable
                    track.pendingCount = 1
                }
                if (track.pendingCount >= SWITCH_FRAMES) show(track, stable, weights)
            }
        }
    }

    private fun show(track: Track, phrase: String, weights: List<Int>) {
        track.shownPhrase = phrase
        track.shownWeights = weights
        track.shownIndex = track.lineIndex.coerceIn(0, (weights.size - 1).coerceAtLeast(0))
        track.pendingPhrase = null
        track.pendingCount = 0
    }

    /** Lectura estable de la frase de un renglón y el largo de sus renglones. */
    private fun stablePhrase(track: Track): Pair<String, List<Int>> =
        stabilizer.stable(track.phrase) ?: (track.phrase to track.lineWeights)

    /**
     * Copia inmutable para dibujar. A cada renglón le asigna su parte de la traducción de la frase.
     * Mantiene la traducción anterior mientras llega la nueva.
     */
    @Synchronized
    fun snapshot(translationOf: (String) -> String?, splitByCharacters: Boolean): List<TrackedText> =
        // Solo renglones confirmados (vistos en varias lecturas): evita cuadros que parpadean
        tracks.filter { it.hits >= MIN_HITS_TO_SHOW && it.shownPhrase != null }.map { track ->
            val piece = translationOf(track.shownPhrase!!)?.let { full ->
                if (full == TranslationManager.SKIP) {
                    TranslationManager.SKIP
                } else {
                    val lines = LineSplitter.split(full, track.shownWeights, splitByCharacters)
                    lines.getOrElse(track.shownIndex.coerceAtMost(lines.lastIndex)) { "" }
                }
            }
            val translation = piece?.also { track.lastTranslation = it } ?: track.lastTranslation
            TrackedText(
                id = track.id,
                text = track.text,
                translation = translation,
                centerX = track.anchorX,
                centerY = track.anchorY,
                width = track.width,
                height = track.height,
                angle = track.angle,
                anchorOffsetX = track.anchorOffsetX,
                anchorOffsetY = track.anchorOffsetY,
                backgroundColor = track.background,
                textColor = track.foreground,
            )
        }

    private fun newTrack(detection: Detection, offsetX: Float, offsetY: Float) = Track(
        id = nextId++,
        text = detection.text,
        phrase = detection.phrase,
        lineIndex = detection.lineIndex,
        lineWeights = detection.lineWeights,
        anchorX = detection.centerX,
        anchorY = detection.centerY,
        anchorOffsetX = offsetX,
        anchorOffsetY = offsetY,
        width = detection.width,
        height = detection.height,
        angle = detection.angle,
        background = detection.backgroundColor,
        foreground = detection.textColor,
        observedX = detection.centerX,
        observedY = detection.centerY,
        observedOffsetX = offsetX,
        observedOffsetY = offsetY,
    )

    private fun predictedX(track: Track, offsetX: Float): Float =
        track.anchorX + calibrator.gainX * (offsetX - track.anchorOffsetX)

    private fun predictedY(track: Track, offsetY: Float): Float =
        track.anchorY + calibrator.gainY * (offsetY - track.anchorOffsetY)

    private fun follow(track: Track, detection: Detection, offsetX: Float, offsetY: Float) {
        // 1. Autocalibrar con el movimiento real desde la lectura anterior (solo lecturas seguidas)
        if (track.missedFrames == 0 && detection.text == track.text) {
            calibrator.add(
                observedX = detection.centerX - track.observedX,
                predictedX = offsetX - track.observedOffsetX,
                observedY = detection.centerY - track.observedY,
                predictedY = offsetY - track.observedOffsetY,
                lineHeight = detection.height,
            )
        }
        track.observedX = detection.centerX
        track.observedY = detection.centerY
        track.observedOffsetX = offsetX
        track.observedOffsetY = offsetY

        // 2. Estabilizar la posición: comparar con la predicción del giroscopio
        val predictedX = predictedX(track, offsetX)
        val predictedY = predictedY(track, offsetY)
        val errorX = detection.centerX - predictedX
        val errorY = detection.centerY - predictedY
        val error = hypot(errorX, errorY) / max(detection.height, 1f)
        val follow = when {
            error < JITTER_THRESHOLD -> 0.1f  // temblor del OCR: casi no mover
            error < MOVE_THRESHOLD -> 0.5f    // pequeño desajuste: corregir a medias
            else -> 1f                         // se movió de verdad: seguirlo
        }
        track.anchorX = predictedX + errorX * follow
        track.anchorY = predictedY + errorY * follow
        track.anchorOffsetX = offsetX
        track.anchorOffsetY = offsetY

        // 3. Estabilizar tamaño e inclinación: ignorar pequeñas variaciones del OCR
        track.width = smoothSize(track.width, detection.width)
        track.height = smoothSize(track.height, detection.height)
        track.angle += (detection.angle - track.angle) * if (abs(detection.angle - track.angle) < 4f) 0.1f else 0.5f

        track.background = ColorUtils.blendARGB(track.background, detection.backgroundColor, 0.2f)
        track.foreground = ColorUtils.blendARGB(track.foreground, detection.textColor, 0.2f)
        track.missedFrames = 0
        track.hits++

        // 4. Frase a la que pertenece el renglón (define qué parte de la traducción le toca)
        track.phrase = detection.phrase
        track.lineIndex = detection.lineIndex
        track.lineWeights = detection.lineWeights

        adoptText(track, detection.text)
    }

    /**
     * Quita los cuadros que el OCR no vio en esta lectura si se superponen con uno que sí vio:
     * es el mismo texto leído de otra forma, y dejarlo produciría cuadros encimados.
     */
    private fun removeGhosts(offsetX: Float, offsetY: Float) {
        val fresh = tracks.filter { it.missedFrames == 0 }.map { boundsOf(it, offsetX, offsetY) }
        if (fresh.isEmpty()) return
        tracks.removeAll { track ->
            track.missedFrames > 0 && boundsOf(track, offsetX, offsetY).let { stale ->
                fresh.any { overlapRatio(stale, it) > GHOST_OVERLAP }
            }
        }
    }

    private fun boundsOf(track: Track, offsetX: Float, offsetY: Float): RectF {
        val cx = predictedX(track, offsetX)
        val cy = predictedY(track, offsetY)
        return RectF(cx - track.width / 2, cy - track.height / 2, cx + track.width / 2, cy + track.height / 2)
    }

    /** Fracción del rectángulo más pequeño que queda tapada por el otro. */
    private fun overlapRatio(a: RectF, b: RectF): Float {
        val w = min(a.right, b.right) - max(a.left, b.left)
        val h = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (w <= 0f || h <= 0f) return 0f
        val smaller = min(a.width() * a.height(), b.width() * b.height()).coerceAtLeast(1f)
        return w * h / smaller
    }

    private fun smoothSize(current: Float, measured: Float): Float {
        val change = abs(measured - current) / max(current, 1f)
        val follow = if (change < SIZE_JITTER) 0.1f else 0.5f
        return current + (measured - current) * follow
    }

    /** El OCR a veces lee mal una letra: solo se cambia el texto si la nueva lectura se repite. */
    private fun adoptText(track: Track, newText: String) {
        if (newText == track.text) {
            track.candidateText = null
            track.candidateHits = 0
            return
        }
        if (newText == track.candidateText) {
            track.candidateHits++
        } else {
            track.candidateText = newText
            track.candidateHits = 1
        }
        if (track.candidateHits >= 3) {
            track.text = newText
            track.candidateText = null
            track.candidateHits = 0
        }
    }

    private fun isSameText(track: Track, detection: Detection, offsetX: Float, offsetY: Float): Boolean {
        val sizeRatio = detection.height / max(track.height, 1f)
        if (sizeRatio !in 0.5f..2f) return false
        val dist = distance(track, detection, offsetX, offsetY)
        val similar = TextSimilarity.of(track.text, detection.text)
        return (similar >= 0.8f && dist < 3f) || (similar >= 0.5f && dist < 1f)
    }

    /** Distancia entre la posición predicha del renglón y la detección, medida en alturas de renglón. */
    private fun distance(track: Track, detection: Detection, offsetX: Float, offsetY: Float): Float =
        hypot(
            detection.centerX - predictedX(track, offsetX),
            detection.centerY - predictedY(track, offsetY),
        ) / max(detection.height, 1f)

    private companion object {
        /** Lecturas seguidas del OCR sin ver un renglón antes de quitarlo. */
        const val MAX_MISSED_FRAMES = 2

        /** Lecturas necesarias para mostrar un renglón (descarta lecturas sueltas erróneas). */
        const val MIN_HITS_TO_SHOW = 2

        /** Lecturas seguidas que necesita otra frase para reemplazar la mostrada en un renglón. */
        const val SWITCH_FRAMES = 4

        /** Error (en alturas de renglón) que se considera temblor del OCR. */
        const val JITTER_THRESHOLD = 0.45f

        /** Error a partir del cual se considera que el texto se movió de verdad. */
        const val MOVE_THRESHOLD = 1.0f

        /** Cambio relativo de tamaño que se ignora (variación normal del recuadro del OCR). */
        const val SIZE_JITTER = 0.2f

        /** Superposición a partir de la cual un cuadro viejo se considera fantasma. */
        const val GHOST_OVERLAP = 0.3f
    }
}
