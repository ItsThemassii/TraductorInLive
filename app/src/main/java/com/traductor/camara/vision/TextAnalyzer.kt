package com.traductor.camara.vision

import android.graphics.Matrix
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.text.TextRecognizer
import com.traductor.camara.camera.CameraOptics
import com.traductor.camara.model.Detection
import java.util.concurrent.Executor
import kotlin.math.hypot
import kotlin.math.max

/**
 * Analiza cada fotograma de la cámara en memoria:
 * 1. Lee el texto con ML Kit, con las coordenadas ya convertidas a la vista de cámara
 *    (CameraX entrega la matriz exacta, así el overlay queda alineado con lo que se ve).
 * 2. Toma el color de fondo y de letra de cada bloque.
 * El fotograma se cierra al terminar y nunca se guarda.
 */
class TextAnalyzer(
    private val executor: Executor,
    private val optics: CameraOptics?,
    private val onFrame: (detections: List<Detection>, frameTimeNs: Long, focalPx: Float) -> Unit,
) : ImageAnalysis.Analyzer {

    @Volatile
    private var recognizer: TextRecognizer? = null

    @Volatile
    private var lineSeparator: String = " "

    /** Matriz de CameraX: coordenadas del sensor completo → píxeles de la vista. */
    @Volatile
    private var sensorToView: Matrix? = null

    /** Zoom de la cámara: con más zoom, un mismo giro del teléfono mueve más la imagen. */
    @Volatile
    var zoomRatio: Float = 1f

    /** Cambia el lector de texto. El anterior se cierra cuando termina el fotograma en curso. */
    fun setRecognizer(newRecognizer: TextRecognizer, separator: String) {
        val old = recognizer
        lineSeparator = separator
        recognizer = newRecognizer
        if (old != null) executor.execute { old.close() }
    }

    fun close() {
        val old = recognizer
        recognizer = null
        if (old != null) executor.execute { old.close() }
    }

    override fun getTargetCoordinateSystem(): Int = ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED

    override fun updateTransform(matrix: Matrix?) {
        sensorToView = matrix?.let { Matrix(it) }
    }

    @ExperimentalGetImage
    override fun analyze(image: ImageProxy) {
        image.use { proxy ->
            val startNs = SystemClock.elapsedRealtimeNanos()
            val frameTimeNs = captureTime(proxy, startNs)
            val currentRecognizer = recognizer ?: return
            val sensorToViewMatrix = sensorToView ?: return
            val mediaImage = proxy.image ?: return
            val transforms = Transforms.build(proxy, sensorToViewMatrix) ?: return

            val result = try {
                Tasks.await(
                    currentRecognizer.process(
                        mediaImage,
                        transforms.rotationDegrees,
                        transforms.rotatedToView,
                    )
                )
            } catch (e: Exception) {
                Log.w(TAG, "Fallo del OCR", e)
                return
            }

            val toBuffer = transforms.viewToBuffer
            val sampler = YuvSampler(proxy)
            val separator = lineSeparator
            // Posibles sistemas de coordenadas de las esquinas de ML Kit
            val cornerCandidates = listOf(Matrix(), transforms.rotatedToView, transforms.bufferToView)

            // Todos los renglones con su posición, sin importar en qué bloque los puso ML Kit
            val lines = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val text = line.text.trim()
                if (text.isEmpty()) return@mapNotNull null
                val geometry = LineGeometry.from(line.cornerPoints, line.boundingBox, cornerCandidates)
                    ?: return@mapNotNull null
                LineInfo(text, geometry)
            }

            val detections = PhraseBuilder.build(lines, PHRASE_ENDINGS).flatMap { phraseLines ->
                val phrase = phraseLines.joinToString(separator) { it.text }
                val weights = phraseLines.map { it.text.length.coerceAtLeast(1) }

                phraseLines.mapIndexed { index, line ->
                    val geometry = line.geometry
                    val bufferRect = RectF(geometry.bounds).also { toBuffer.mapRect(it) }
                    val (background, textColor) = ColorSampler.sample(sampler, bufferRect)

                    Detection(
                        text = line.text,
                        phrase = phrase,
                        lineIndex = index,
                        lineWeights = weights,
                        centerX = geometry.centerX,
                        centerY = geometry.centerY,
                        width = geometry.width,
                        height = geometry.height,
                        angle = geometry.angleDegrees,
                        backgroundColor = background,
                        textColor = textColor,
                    )
                }
            }

            val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000
            Log.d(TAG, "OCR ${elapsedMs} ms, ${detections.size} renglones")
            onFrame(detections, frameTimeNs, focalPx(proxy, transforms.bufferToView))
        }
    }

    /** Momento en que la cámara capturó el fotograma (si el reloj del sensor es compatible). */
    private fun captureTime(proxy: ImageProxy, fallbackNs: Long): Long {
        val timestamp = proxy.imageInfo.timestamp
        val age = fallbackNs - timestamp
        return if (age in 0..1_000_000_000L) timestamp else fallbackNs
    }

    /** Distancia focal en píxeles de la vista, para convertir el giro del teléfono en desplazamiento. */
    private fun focalPx(proxy: ImageProxy, toView: Matrix): Float {
        val points = floatArrayOf(0f, 0f, 1f, 0f)
        toView.mapPoints(points)
        val viewPxPerBufferPx = hypot(points[2] - points[0], points[3] - points[1])
        val bufferLongSide = max(proxy.width, proxy.height).toFloat()
        val focalRatio = optics?.let { it.focalLengthMm / it.sensorLongSideMm } ?: DEFAULT_FOCAL_RATIO
        return focalRatio * bufferLongSide * viewPxPerBufferPx * zoomRatio.coerceAtLeast(0.1f)
    }

    private companion object {
        const val TAG = "Traductor"

        /** Signos que cierran una frase (incluye los de chino y japonés). */
        val PHRASE_ENDINGS = setOf('.', '!', '?', '…', '。', '！', '？')

        /** Valor típico de la cámara principal de un teléfono (≈ 26 mm equivalentes). */
        const val DEFAULT_FOCAL_RATIO = 0.75f
    }
}
