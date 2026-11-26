package com.traductor.camara.model

/**
 * Un renglón de texto detectado en un fotograma.
 *
 * El renglón pertenece a una frase ([phrase]) que puede ocupar varios renglones.
 * La frase se traduce completa (para no perder el contexto) y luego la traducción
 * se reparte entre sus renglones según [lineWeights]; a este renglón le toca la parte [lineIndex].
 *
 * Geometría en píxeles de la vista de cámara: centro, tamaño y ángulo (grados) del renglón,
 * para dibujar la traducción exactamente encima aunque el texto esté inclinado.
 */
data class Detection(
    val text: String,
    val phrase: String,
    val lineIndex: Int,
    val lineWeights: List<Int>,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val angle: Float,
    val backgroundColor: Int,
    val textColor: Int,
)

/**
 * Renglón seguido entre fotogramas, listo para dibujarse.
 *
 * Guarda un "ancla": la posición en pantalla ([centerX], [centerY]) y el desplazamiento
 * del giroscopio en ese momento ([anchorOffsetX], [anchorOffsetY]). Para dibujarlo ahora:
 *   posición = ancla + ganancia × (desplazamiento actual − desplazamiento del ancla)
 *
 * [translation]: la parte de la traducción que va en este renglón; vacía si no se debe mostrar.
 */
data class TrackedText(
    val id: Long,
    val text: String,
    val translation: String?,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val angle: Float,
    val anchorOffsetX: Float,
    val anchorOffsetY: Float,
    val backgroundColor: Int,
    val textColor: Int,
)

/** Estado del movimiento del teléfono en este instante, para proyectar las anclas a la pantalla. */
data class MotionNow(
    val offsetX: Float,
    val offsetY: Float,
    val gainX: Float,
    val gainY: Float,
)
