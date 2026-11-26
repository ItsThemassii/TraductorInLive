package com.traductor.camara.vision

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import com.traductor.camara.model.PhotoLine
import com.traductor.camara.tracking.TextSimilarity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Lee el texto de una foto con la mayor precisión posible.
 *
 * A diferencia del modo en vivo (imagen pequeña, lectura rápida), aquí hay tiempo:
 * 0. Se averigua en qué dirección está el texto (si la foto salió girada o de lado)
 *    y se lee sobre una copia con el texto derecho.
 * 1. Se lee la foto completa en alta resolución.
 * 2. Cada renglón pequeño o dudoso (confianza baja) se recorta, se amplía y se vuelve a leer.
 *    La segunda lectura se usa solo si el OCR está más seguro y el texto es coherente con la primera.
 * 3. Los renglones se agrupan en frases por su posición ([PhraseBuilder]).
 * 4. Se toman los colores del letrero para dibujar la traducción encima.
 */
internal object PhotoReader {

    /** Signos que cierran una frase (incluye los de chino y japonés). */
    val ENDINGS = setOf('.', '!', '?', '…', '。', '！', '？')

    /** Altura a la que se amplía un renglón pequeño para volver a leerlo. */
    private const val TARGET_LINE_HEIGHT = 72f

    /** Renglones más bajos que esto (en píxeles) se vuelven a leer ampliados. */
    private const val REREAD_BELOW_HEIGHT = 56f

    /** Renglones con menos confianza que esto se vuelven a leer. */
    private const val REREAD_BELOW_CONFIDENCE = 0.9f

    private const val MAX_REREADS = 120

    /** Tamaño de la copia pequeña con la que se busca la dirección del texto. */
    private const val DETECT_SIDE = 1600f

    /**
     * @return las frases con sus renglones, en coordenadas de la foto tal como salió
     *   (si la foto salió girada, cada renglón trae su inclinación para dibujar la traducción igual).
     */
    suspend fun read(bitmap: Bitmap, recognizer: TextRecognizer, separator: String): List<Pair<String, List<PhotoLine>>> =
        withContext(Dispatchers.Default) {
            // 1. ¿En qué dirección está el texto? (la foto pudo salir girada)
            val rotation = textRotation(bitmap, recognizer)
            coroutineContext.ensureActive()

            // 2. Trabajar sobre una copia con el texto derecho; al final todo vuelve a la foto original
            val toUpright = uprightMatrix(bitmap.width, bitmap.height, rotation)
            val upright = if (rotation == 0) bitmap else {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, toUpright, true)
            }
            val toPhoto = Matrix().also { toUpright.invert(it) }

            try {
                val result = recognizer.process(InputImage.fromBitmap(upright, 0)).await()
                val identity = listOf(Matrix())
                var rereads = 0

                val lines = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    coroutineContext.ensureActive()
                    var text = line.text.trim()
                    if (text.isEmpty()) return@mapNotNull null
                    val geometry = LineGeometry.from(line.cornerPoints, line.boundingBox, identity)
                        ?: return@mapNotNull null
                    val doubtful = geometry.height < REREAD_BELOW_HEIGHT || line.confidence < REREAD_BELOW_CONFIDENCE
                    if (doubtful && rereads < MAX_REREADS) {
                        rereads++
                        reread(upright, geometry, recognizer, text, line.confidence)?.let { text = it }
                    }
                    LineInfo(text, geometry)
                }

                val sampler = BitmapSampler(upright)
                PhraseBuilder.build(lines, ENDINGS).map { group ->
                    val phrase = joinLines(group.map { it.text }, separator)
                    phrase to group.map { line ->
                        val g = line.geometry
                        val (background, textColor) = ColorSampler.sample(sampler, RectF(g.bounds))
                        // Centro e inclinación en la foto original
                        val center = floatArrayOf(g.centerX, g.centerY).also { toPhoto.mapPoints(it) }
                        PhotoLine(
                            text = line.text,
                            centerX = center[0],
                            centerY = center[1],
                            width = g.width,
                            height = g.height,
                            angle = normalizeAngle(g.angleDegrees - rotation),
                            backgroundColor = background,
                            textColor = textColor,
                        )
                    }
                }
            } finally {
                if (upright !== bitmap) upright.recycle()
            }
        }

    /**
     * Prueba leer la foto girada 0°, 90°, 270° y 180° (en una copia pequeña, rápido)
     * y elige la dirección en la que el OCR lee más texto con más seguridad.
     * Si a 0° ya se lee bien, no prueba las demás.
     */
    private suspend fun textRotation(bitmap: Bitmap, recognizer: TextRecognizer): Int {
        val longSide = maxOf(bitmap.width, bitmap.height)
        val scale = (DETECT_SIDE / longSide).coerceAtMost(1f)
        val small = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        } else {
            bitmap
        }
        try {
            var bestRotation = 0
            var bestScore = -1.0
            for (rotation in intArrayOf(0, 90, 270, 180)) {
                val lines = try {
                    recognizer.process(InputImage.fromBitmap(small, rotation)).await().textBlocks.flatMap { it.lines }
                } catch (_: Exception) {
                    continue
                }
                var letters = 0
                var score = 0.0
                var sure = 0.0
                lines.forEach { line ->
                    val count = line.text.count { it.isLetterOrDigit() }
                    letters += count
                    score += count * (0.3 + line.confidence)
                    sure += count * line.confidence
                }
                if (score > bestScore) {
                    bestScore = score
                    bestRotation = rotation
                }
                // Derecha y bien leída: no hace falta probar otras direcciones
                if (rotation == 0 && letters >= 20 && sure >= letters * 0.8) break
            }
            return bestRotation
        } finally {
            if (small !== bitmap) small.recycle()
        }
    }

    /** Matriz que gira la foto [rotation] grados (en sentido horario) y la deja en (0, 0). */
    private fun uprightMatrix(width: Int, height: Int, rotation: Int): Matrix = Matrix().apply {
        postRotate(rotation.toFloat())
        val corners = floatArrayOf(0f, 0f, width.toFloat(), 0f, 0f, height.toFloat(), width.toFloat(), height.toFloat())
        mapPoints(corners)
        val minX = minOf(minOf(corners[0], corners[2]), minOf(corners[4], corners[6]))
        val minY = minOf(minOf(corners[1], corners[3]), minOf(corners[5], corners[7]))
        postTranslate(-minX, -minY)
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /**
     * Une los renglones de una frase. Si un renglón termina en guion y el siguiente empieza
     * en minúscula, es una palabra partida ("transla-" + "tion" → "translation").
     */
    fun joinLines(texts: List<String>, separator: String): String = buildString {
        texts.forEachIndexed { index, text ->
            if (index == 0) {
                append(text)
                return@forEachIndexed
            }
            val hyphenated = separator.isNotEmpty() && endsWith('-') &&
                text.firstOrNull()?.isLowerCase() == true
            if (hyphenated) {
                deleteCharAt(length - 1)
            } else {
                append(separator)
            }
            append(text)
        }
    }

    /** Recorta el renglón, lo amplía y lo vuelve a leer. Devuelve el texto nuevo si es mejor. */
    private suspend fun reread(
        bitmap: Bitmap,
        geometry: LineGeometry,
        recognizer: TextRecognizer,
        original: String,
        originalConfidence: Float,
    ): String? {
        val bounds = geometry.bounds
        val padX = geometry.height * 0.6f
        val padY = geometry.height * 0.3f
        val left = (bounds.left - padX).toInt().coerceIn(0, bitmap.width - 1)
        val top = (bounds.top - padY).toInt().coerceIn(0, bitmap.height - 1)
        val right = (bounds.right + padX).toInt().coerceIn(left + 1, bitmap.width)
        val bottom = (bounds.bottom + padY).toInt().coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top
        if (width < 8 || height < 8) return null

        val scale = (TARGET_LINE_HEIGHT / geometry.height).coerceIn(1f, 4f)
        val crop = Bitmap.createBitmap(bitmap, left, top, width, height)
        val scaled = if (scale > 1.05f) {
            Bitmap.createScaledBitmap(crop, (width * scale).toInt(), (height * scale).toInt(), true)
        } else {
            crop
        }

        try {
            val result = recognizer.process(InputImage.fromBitmap(scaled, 0)).await()
            // Solo los trozos que están en la misma fila que el renglón (no los vecinos de arriba/abajo)
            val rowCenter = (bounds.centerY() - top) * scale
            val rowTolerance = geometry.height * scale * 0.5f
            val sameRow = result.textBlocks.flatMap { it.lines }
                .filter { line ->
                    val box = line.boundingBox ?: return@filter false
                    abs(box.exactCenterY() - rowCenter) < rowTolerance
                }
                .sortedBy { it.boundingBox?.left ?: 0 }
            if (sameRow.isEmpty()) return null

            val text = sameRow.joinToString(" ") { it.text.trim() }.trim()
            val confidence = sameRow.map(Text.Line::getConfidence).average().toFloat()
            if (text.isEmpty() || text == original) return null
            if (TextSimilarity.of(text, original) < 0.5f) return null
            if (confidence <= originalConfidence + 0.02f) return null
            return text
        } catch (_: Exception) {
            return null
        } finally {
            if (scaled !== crop) scaled.recycle()
            if (crop !== bitmap) crop.recycle()
        }
    }
}
