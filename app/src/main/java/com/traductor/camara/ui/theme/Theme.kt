package com.traductor.camara.ui.theme

import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.traductor.camara.settings.AccentColor
import com.traductor.camara.settings.OverlayFont

/** Tema oscuro elegante (ideal para una app de cámara) con el color de acento elegido. */
@Composable
fun TraductorTheme(accent: AccentColor, content: @Composable () -> Unit) {
    val primary = Color(accent.argb)
    val scheme = darkColorScheme(
        primary = primary,
        onPrimary = Color(0xFF0C0E13),
        primaryContainer = Color(0xFF242833),
        onPrimaryContainer = primary,
        secondary = primary,
        onSecondary = Color(0xFF0C0E13),
        background = Color(0xFF0D0F13),
        onBackground = Color(0xFFE9EAEE),
        surface = Color(0xFF13151A),
        onSurface = Color(0xFFE9EAEE),
        surfaceVariant = Color(0xFF22252C),
        onSurfaceVariant = Color(0xFFA9AEB8),
        surfaceContainerLowest = Color(0xFF0B0C10),
        surfaceContainerLow = Color(0xFF16181E),
        surfaceContainer = Color(0xFF1A1D23),
        surfaceContainerHigh = Color(0xFF22252C),
        surfaceContainerHighest = Color(0xFF2A2D35),
        outline = Color(0xFF3B3F48),
        outlineVariant = Color(0xFF2A2D34),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Fondo translúcido de los controles sobre la cámara. */
val GlassColor = Color(0xB3121419)
val GlassBorder = Color(0x1FFFFFFF)

fun OverlayFont.typeface(bold: Boolean): Typeface {
    val style = if (bold) Typeface.BOLD else Typeface.NORMAL
    return when (this) {
        OverlayFont.SANS -> Typeface.create(Typeface.SANS_SERIF, style)
        OverlayFont.SERIF -> Typeface.create(Typeface.SERIF, style)
        OverlayFont.CONDENSED -> Typeface.create("sans-serif-condensed", style)
        OverlayFont.MONO -> Typeface.create(Typeface.MONOSPACE, style)
    }
}

fun OverlayFont.fontFamily(bold: Boolean): FontFamily = FontFamily(typeface(bold))
