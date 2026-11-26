package com.traductor.camara.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import com.traductor.camara.model.MotionNow
import com.traductor.camara.model.TrackedText
import com.traductor.camara.settings.AppSettings
import com.traductor.camara.settings.OverlayColors
import com.traductor.camara.ui.theme.typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dibuja cada renglón traducido exactamente sobre su renglón original:
 * misma posición, mismo alto, mismo ancho y misma inclinación.
 * Se redibuja en cada cuadro de pantalla sumando el movimiento actual del teléfono
 * ([currentMotion], giroscopio calibrado), para que la traducción acompañe al texto.
 */
@Composable
fun TranslationOverlay(
    tracks: List<TrackedText>,
    currentMotion: () -> MotionNow,
    settings: AppSettings,
    modifier: Modifier = Modifier,
) {
    val renderer = remember { LineRenderer() }
    var frameTick by remember { mutableLongStateOf(0L) }
    val hasTracks = tracks.isNotEmpty()

    LaunchedEffect(hasTracks) {
        while (hasTracks) {
            withFrameMillis { frameTick = it }
        }
    }

    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick // leer el valor fuerza el redibujado en cada cuadro
        val motion = currentMotion()
        val canvas = drawContext.canvas.nativeCanvas
        renderer.applyStyle(settings)
        tracks.forEach { renderer.draw(canvas, it, motion) }
    }
}

/**
 * Ajusta el texto traducido a la caja del renglón original:
 * 1. Tamaño de letra según la altura del renglón.
 * 2. Si es más largo que el original, primero se estrecha la letra (hasta 70 %)
 *    y, si aún no cabe, se reduce el tamaño. Si es más corto, se centra.
 * Nunca se sale de la caja ni cambia de renglón.
 */
internal class LineRenderer {

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private var style: AppSettings? = null

    /** Aplica la personalización elegida (colores, opacidad y tipo de letra). */
    fun applyStyle(settings: AppSettings) {
        if (settings === style) return
        style = settings
        textPaint.typeface = settings.overlayFont.typeface(settings.boldText)
    }

    private fun backgroundFor(sampled: Int): Int = when (style?.overlayColors) {
        OverlayColors.LIGHT -> LIGHT_BACKGROUND
        OverlayColors.DARK -> DARK_BACKGROUND
        else -> sampled
    }

    private fun textColorFor(sampled: Int): Int = when (style?.overlayColors) {
        OverlayColors.LIGHT -> DARK_BACKGROUND
        OverlayColors.DARK -> LIGHT_BACKGROUND
        else -> sampled
    }

    fun draw(canvas: android.graphics.Canvas, track: TrackedText, motion: MotionNow) {
        val translation = track.translation ?: return
        if (translation.isEmpty()) return // texto descartado (marca, enlace, ya traducido...)

        // Ancla + movimiento del teléfono desde entonces (giroscopio calibrado)
        val centerX = track.centerX + motion.gainX * (motion.offsetX - track.anchorOffsetX)
        val centerY = track.centerY + motion.gainY * (motion.offsetY - track.anchorOffsetY)
        drawLine(
            canvas, translation, centerX, centerY, track.width, track.height, track.angle,
            track.backgroundColor, track.textColor,
        )
    }

    /** Dibuja una caja con el texto ajustado, centrada en ([centerX], [centerY]) y girada [angle] grados. */
    fun drawLine(
        canvas: android.graphics.Canvas,
        text: String,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        angle: Float,
        backgroundColor: Int,
        textColor: Int,
    ) {
        if (text.isEmpty()) return

        // Margen lateral mayor: tapa letras iniciales decorativas que el OCR deja fuera del renglón
        val padX = height * 0.22f
        val padY = height * 0.12f
        val halfWidth = width / 2f + padX
        val halfHeight = height / 2f + padY

        canvas.save()
        canvas.rotate(angle, centerX, centerY)

        // Fondo con el color del letrero, tapando el texto original
        backgroundPaint.color = backgroundFor(backgroundColor)
        backgroundPaint.alpha = (255 * (style?.overlayOpacity ?: 0.94f)).roundToInt()
        val radius = height * 0.15f
        canvas.drawRoundRect(
            centerX - halfWidth, centerY - halfHeight,
            centerX + halfWidth, centerY + halfHeight,
            radius, radius, backgroundPaint,
        )

        // Texto ajustado al ancho y alto del renglón
        fitText(text, width, height)
        textPaint.color = textColorFor(textColor)
        val metrics = textPaint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(text, centerX, baseline, textPaint)

        canvas.restore()
    }

    private fun fitText(text: String, width: Float, height: Float) {
        textPaint.textScaleX = 1f
        textPaint.textSize = max(MIN_TEXT_SIZE, height * 0.85f)

        // Que las mayúsculas y descendentes quepan en la altura del renglón
        val metrics = textPaint.fontMetrics
        val textHeight = metrics.descent - metrics.ascent
        if (textHeight > height * 1.05f) {
            textPaint.textSize = max(MIN_TEXT_SIZE, textPaint.textSize * height * 1.05f / textHeight)
        }

        val measured = textPaint.measureText(text)
        if (measured <= width || measured <= 0f) return

        // Más largo que el original: estrechar la letra y, si no basta, achicarla
        val ratio = width / measured
        textPaint.textScaleX = max(MIN_SCALE_X, ratio)
        if (ratio < MIN_SCALE_X) {
            textPaint.textSize = max(MIN_TEXT_SIZE, textPaint.textSize * min(1f, ratio / MIN_SCALE_X))
        }
    }

    private companion object {
        const val MIN_TEXT_SIZE = 8f

        /** Estrechamiento máximo de la letra antes de reducir su tamaño. */
        const val MIN_SCALE_X = 0.7f

        const val LIGHT_BACKGROUND = 0xFFF8F9FA.toInt()
        const val DARK_BACKGROUND = 0xFF202124.toInt()
    }
}
