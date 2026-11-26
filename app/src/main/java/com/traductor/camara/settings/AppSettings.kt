package com.traductor.camara.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OrientationMode(val label: String) {
    AUTO("Automática"),
    PORTRAIT("Vertical"),
    LANDSCAPE("Horizontal"),
}

enum class AnalysisQuality(val label: String, val width: Int, val height: Int) {
    FAST("Rápida · ahorra batería", 960, 540),
    BALANCED("Equilibrada · recomendada", 1280, 720),
    PRECISE("Precisa · texto pequeño", 1920, 1080),
}

enum class OverlayColors(val label: String) {
    SIGN("Colores del letrero"),
    LIGHT("Claro"),
    DARK("Oscuro"),
}

enum class OverlayFont(val label: String) {
    SANS("Moderna"),
    SERIF("Clásica"),
    CONDENSED("Compacta"),
    MONO("Técnica"),
}

enum class AccentColor(val label: String, val argb: Long) {
    BLUE("Azul", 0xFF8AB4F8),
    TEAL("Turquesa", 0xFF5ED6C6),
    VIOLET("Violeta", 0xFFC0A8F0),
    AMBER("Ámbar", 0xFFFFC46B),
    ROSE("Rosa", 0xFFF4A3C0),
}

/** Todas las preferencias de la app. */
data class AppSettings(
    val orientation: OrientationMode = OrientationMode.AUTO,
    val quality: AnalysisQuality = AnalysisQuality.BALANCED,
    val keepScreenOn: Boolean = true,
    val skipBrands: Boolean = true,
    val skipTargetLanguage: Boolean = true,
    val overlayColors: OverlayColors = OverlayColors.SIGN,
    val overlayOpacity: Float = 0.94f,
    val overlayFont: OverlayFont = OverlayFont.SANS,
    val boldText: Boolean = true,
    val accent: AccentColor = AccentColor.BLUE,
)

/** Guarda y lee los ajustes en el teléfono. */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        save(updated)
        _settings.value = updated
    }

    private fun load(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            orientation = enumOf(K_ORIENTATION, d.orientation),
            quality = enumOf(K_QUALITY, d.quality),
            keepScreenOn = prefs.getBoolean(K_SCREEN_ON, d.keepScreenOn),
            skipBrands = prefs.getBoolean(K_SKIP_BRANDS, d.skipBrands),
            skipTargetLanguage = prefs.getBoolean(K_SKIP_TARGET, d.skipTargetLanguage),
            overlayColors = enumOf(K_COLORS, d.overlayColors),
            overlayOpacity = prefs.getFloat(K_OPACITY, d.overlayOpacity),
            overlayFont = enumOf(K_FONT, d.overlayFont),
            boldText = prefs.getBoolean(K_BOLD, d.boldText),
            accent = enumOf(K_ACCENT, d.accent),
        )
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putString(K_ORIENTATION, s.orientation.name)
            .putString(K_QUALITY, s.quality.name)
            .putBoolean(K_SCREEN_ON, s.keepScreenOn)
            .putBoolean(K_SKIP_BRANDS, s.skipBrands)
            .putBoolean(K_SKIP_TARGET, s.skipTargetLanguage)
            .putString(K_COLORS, s.overlayColors.name)
            .putFloat(K_OPACITY, s.overlayOpacity)
            .putString(K_FONT, s.overlayFont.name)
            .putBoolean(K_BOLD, s.boldText)
            .putString(K_ACCENT, s.accent.name)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOf(key: String, default: T): T =
        prefs.getString(key, null)?.let { name -> runCatching { enumValueOf<T>(name) }.getOrNull() } ?: default

    private companion object {
        const val K_ORIENTATION = "orientacion"
        const val K_QUALITY = "calidad"
        const val K_SCREEN_ON = "pantalla_encendida"
        const val K_SKIP_BRANDS = "omitir_marcas"
        const val K_SKIP_TARGET = "omitir_traducido"
        const val K_COLORS = "colores_overlay"
        const val K_OPACITY = "opacidad_overlay"
        const val K_FONT = "fuente_overlay"
        const val K_BOLD = "negrita"
        const val K_ACCENT = "acento"
    }
}
