package com.traductor.camara.vision

import android.graphics.Matrix
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Conversiones de coordenadas entre la imagen analizada y la vista de cámara.
 *
 * CameraX entrega "sensor → vista". ML Kit devuelve posiciones en la imagen ya girada
 * para que el texto quede derecho, así que hay que encadenar:
 * imagen girada → imagen → sensor → vista.
 *
 * La rotación que se le da a ML Kit se calcula de la propia matriz imagen → vista
 * (cómo se ve realmente la imagen en pantalla), en lugar de confiar en la rotación
 * que informa la cámara, que puede no coincidir al girar el teléfono a horizontal.
 */
internal class Transforms private constructor(
    /** Rotación (0, 90, 180, 270) que deja el texto derecho tal como se ve en pantalla. */
    val rotationDegrees: Int,
    /** Posiciones de ML Kit (imagen girada) → píxeles de la vista. */
    val rotatedToView: Matrix,
    /** Píxeles del búfer de la imagen (sin girar) → píxeles de la vista. */
    val bufferToView: Matrix,
    /** Píxeles de la vista → píxeles del búfer, para leer colores del fotograma. */
    val viewToBuffer: Matrix,
) {
    companion object {
        private val NORMALIZED = RectF(-1f, -1f, 1f, 1f)

        fun build(proxy: ImageProxy, sensorToView: Matrix): Transforms? {
            val sensorToBuffer = Matrix(proxy.imageInfo.sensorToBufferTransformMatrix)
            val bufferToSensor = Matrix()
            if (!sensorToBuffer.invert(bufferToSensor)) return null

            // Búfer → sensor → vista, y su inversa
            val bufferToView = Matrix(bufferToSensor).apply { postConcat(sensorToView) }
            val viewToBuffer = Matrix()
            if (!bufferToView.invert(viewToBuffer)) return null

            // Cuánto está girada la imagen en pantalla (redondeado a múltiplos de 90°)
            val rotation = screenRotationOf(bufferToView)

            // Búfer sin girar → búfer girado (como lo ve ML Kit)
            val source = RectF(0f, 0f, proxy.width.toFloat(), proxy.height.toFloat())
            val rotated = if (rotation % 180 == 0) RectF(source) else RectF(0f, 0f, source.height(), source.width())
            val bufferToRotated = Matrix().apply {
                setRectToRect(source, NORMALIZED, Matrix.ScaleToFit.FILL)
                postRotate(rotation.toFloat())
                postConcat(Matrix().also { it.setRectToRect(NORMALIZED, rotated, Matrix.ScaleToFit.FILL) })
            }

            // Imagen girada → búfer → vista
            val rotatedToBuffer = Matrix()
            if (!bufferToRotated.invert(rotatedToBuffer)) return null
            val rotatedToView = Matrix(rotatedToBuffer).apply { postConcat(bufferToView) }

            return Transforms(rotation, rotatedToView, bufferToView, viewToBuffer)
        }

        /** Ángulo con que el eje horizontal de la imagen aparece en pantalla (sentido horario). */
        private fun screenRotationOf(matrix: Matrix): Int {
            val points = floatArrayOf(0f, 0f, 1f, 0f)
            matrix.mapPoints(points)
            val degrees = Math.toDegrees(
                atan2((points[3] - points[1]).toDouble(), (points[2] - points[0]).toDouble())
            )
            val quarter = (degrees / 90.0).roundToInt()
            return ((quarter * 90) % 360 + 360) % 360
        }
    }
}
