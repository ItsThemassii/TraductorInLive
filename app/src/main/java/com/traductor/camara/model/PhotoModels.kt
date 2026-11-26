package com.traductor.camara.model

import android.graphics.Bitmap

/** Los dos modos principales de la app. */
enum class CaptureMode(val label: String) {
    LIVE("En vivo"),
    PHOTO("Foto"),
}

/** Un renglón de la foto, en píxeles de la foto. */
data class PhotoLine(
    val text: String,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val angle: Float,
    val backgroundColor: Int,
    val textColor: Int,
)

/**
 * Una frase de la foto con sus renglones.
 * @param translation null mientras se traduce; "" si no hace falta traducirla.
 * @param pieces la traducción repartida entre los renglones (uno por renglón).
 */
data class PhotoPhrase(
    val id: Int,
    val original: String,
    val lines: List<PhotoLine>,
    val translation: String? = null,
    val pieces: List<String> = emptyList(),
    val corrected: Boolean = false,
)

/** Estado del modo Foto. La foto solo vive en memoria y se descarta al cerrar. */
sealed interface PhotoState {
    data object None : PhotoState

    data class Working(val bitmap: Bitmap, val message: String) : PhotoState

    data class Ready(val bitmap: Bitmap, val phrases: List<PhotoPhrase>) : PhotoState {
        val translating: Int get() = phrases.count { it.translation == null }
    }

    data class Failed(val bitmap: Bitmap?, val message: String) : PhotoState
}
