package com.traductor.camara.vision

import android.graphics.Matrix
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Posición exacta de un renglón, incluida su inclinación.
 *
 * El recuadro ([Rect]) de ML Kit llega bien convertido a la vista, pero las 4 esquinas
 * pueden venir en otro sistema de coordenadas. Por eso se prueban varias conversiones
 * de las esquinas y se elige la que coincide con el recuadro. Si ninguna coincide,
 * se usa el recuadro sin inclinación (siempre bien ubicado).
 */
internal data class LineGeometry(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val angleDegrees: Float,
    val bounds: RectF,
) {
    companion object {
        /** Inclinación máxima aceptada; más que eso suele ser un error de lectura. */
        private const val MAX_ANGLE = 35f

        /** Coincidencia mínima entre las esquinas convertidas y el recuadro. */
        private const val MIN_MATCH = 0.6f

        /**
         * @param candidates conversiones posibles para las esquinas (identidad, imagen→vista...)
         */
        fun from(corners: Array<Point>?, box: Rect?, candidates: List<Matrix>): LineGeometry? {
            if (box == null || box.width() < 1 || box.height() < 1) return null
            val boxF = RectF(box)
            val fromBox = LineGeometry(
                centerX = boxF.centerX(),
                centerY = boxF.centerY(),
                width = boxF.width(),
                height = boxF.height(),
                angleDegrees = 0f,
                bounds = boxF,
            )
            if (corners == null || corners.size != 4) return fromBox

            val raw = FloatArray(8).also { array ->
                corners.forEachIndexed { i, p ->
                    array[i * 2] = p.x.toFloat()
                    array[i * 2 + 1] = p.y.toFloat()
                }
            }

            // Elegir la conversión cuyas esquinas encajan mejor con el recuadro
            val best = candidates
                .map { matrix -> raw.copyOf().also { matrix.mapPoints(it) } }
                .maxByOrNull { overlap(boundsOf(it), boxF) }
                ?: return fromBox
            if (overlap(boundsOf(best), boxF) < MIN_MATCH) return fromBox

            val (x0, y0) = best[0] to best[1] // arriba-izquierda
            val (x1, y1) = best[2] to best[3] // arriba-derecha
            val (x3, y3) = best[6] to best[7] // abajo-izquierda
            val width = hypot(x1 - x0, y1 - y0)
            val height = hypot(x3 - x0, y3 - y0)
            val angle = Math.toDegrees(atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())).toFloat()
            if (width < 1f || height < 1f || abs(angle) > MAX_ANGLE) return fromBox

            return LineGeometry(
                centerX = (best[0] + best[2] + best[4] + best[6]) / 4f,
                centerY = (best[1] + best[3] + best[5] + best[7]) / 4f,
                width = width,
                height = height,
                angleDegrees = angle,
                bounds = boxF,
            )
        }

        private fun boundsOf(points: FloatArray): RectF = RectF(
            min(min(points[0], points[2]), min(points[4], points[6])),
            min(min(points[1], points[3]), min(points[5], points[7])),
            max(max(points[0], points[2]), max(points[4], points[6])),
            max(max(points[1], points[3]), max(points[5], points[7])),
        )

        /** Intersección sobre unión de dos rectángulos (1 = idénticos, 0 = no se tocan). */
        private fun overlap(a: RectF, b: RectF): Float {
            val w = min(a.right, b.right) - max(a.left, b.left)
            val h = min(a.bottom, b.bottom) - max(a.top, b.top)
            if (w <= 0f || h <= 0f) return 0f
            val intersection = w * h
            val union = a.width() * a.height() + b.width() * b.height() - intersection
            return if (union <= 0f) 0f else intersection / union
        }
    }
}
