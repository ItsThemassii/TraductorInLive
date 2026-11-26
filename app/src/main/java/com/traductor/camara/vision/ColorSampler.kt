package com.traductor.camara.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import kotlin.math.abs

/** Algo de donde se pueden leer colores de píxeles. */
internal fun interface PixelSource {
    fun rgb(px: Int, py: Int): Int
}

/** Lee colores de una foto ya tomada (modo Foto). */
internal class BitmapSampler(private val bitmap: Bitmap) : PixelSource {
    override fun rgb(px: Int, py: Int): Int =
        bitmap.getPixel(px.coerceIn(0, bitmap.width - 1), py.coerceIn(0, bitmap.height - 1))
}

/** Lee colores RGB directamente del fotograma YUV, sin crear ningún bitmap ni archivo. */
internal class YuvSampler(image: ImageProxy) : PixelSource {
    private val yPlane = image.planes[0]
    private val uPlane = image.planes[1]
    private val vPlane = image.planes[2]
    private val width = image.width
    private val height = image.height

    override fun rgb(px: Int, py: Int): Int {
        val x = px.coerceIn(0, width - 1)
        val y = py.coerceIn(0, height - 1)
        val luma = read(yPlane, y * yPlane.rowStride + x * yPlane.pixelStride)
        val cx = x / 2
        val cy = y / 2
        val cb = read(uPlane, cy * uPlane.rowStride + cx * uPlane.pixelStride) - 128
        val cr = read(vPlane, cy * vPlane.rowStride + cx * vPlane.pixelStride) - 128

        val r = (luma + 1.402f * cr).toInt().coerceIn(0, 255)
        val g = (luma - 0.344136f * cb - 0.714136f * cr).toInt().coerceIn(0, 255)
        val b = (luma + 1.772f * cb).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun read(plane: ImageProxy.PlaneProxy, index: Int): Int {
        val buffer = plane.buffer
        return buffer.get(index.coerceIn(0, buffer.limit() - 1)).toInt() and 0xFF
    }
}

/**
 * Estima el color de fondo y el color de las letras de un letrero.
 * Toma una cuadrícula de puntos dentro del recuadro y los separa en claros y oscuros:
 * el grupo más grande es el fondo y el otro son las letras.
 */
internal object ColorSampler {
    private const val COLUMNS = 14
    private const val ROWS = 6
    private const val MIN_CONTRAST = 60f

    fun sample(sampler: PixelSource, region: RectF): Pair<Int, Int> {
        val count = COLUMNS * ROWS
        val colors = IntArray(count)
        val lumas = FloatArray(count)
        var minLuma = 255f
        var maxLuma = 0f

        for (row in 0 until ROWS) {
            for (col in 0 until COLUMNS) {
                val x = region.left + region.width() * (col + 0.5f) / COLUMNS
                val y = region.top + region.height() * (row + 0.5f) / ROWS
                val i = row * COLUMNS + col
                colors[i] = sampler.rgb(x.toInt(), y.toInt())
                lumas[i] = luma(colors[i])
                if (lumas[i] < minLuma) minLuma = lumas[i]
                if (lumas[i] > maxLuma) maxLuma = lumas[i]
            }
        }

        val threshold = (minLuma + maxLuma) / 2f
        val dark = colors.filterIndexed { i, _ -> lumas[i] < threshold }
        val light = colors.filterIndexed { i, _ -> lumas[i] >= threshold }
        val (backgroundGroup, textGroup) = if (light.size >= dark.size) light to dark else dark to light

        val background = average(backgroundGroup)
        var text = if (textGroup.isEmpty()) background else average(textGroup)
        if (abs(luma(background) - luma(text)) < MIN_CONTRAST) {
            text = if (luma(background) > 140f) Color.BLACK else Color.WHITE
        }
        return background to text
    }

    private fun luma(color: Int): Float =
        0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)

    private fun average(colors: List<Int>): Int {
        if (colors.isEmpty()) return Color.BLACK
        var r = 0
        var g = 0
        var b = 0
        colors.forEach {
            r += Color.red(it)
            g += Color.green(it)
            b += Color.blue(it)
        }
        return Color.rgb(r / colors.size, g / colors.size, b / colors.size)
    }
}
