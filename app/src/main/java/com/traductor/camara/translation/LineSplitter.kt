package com.traductor.camara.translation

/**
 * Reparte la traducción de una frase entre los renglones que ocupaba el original,
 * en proporción al largo de cada renglón. Así cada renglón traducido queda en el lugar
 * de su renglón original, como en un letrero real.
 *
 * Ejemplo: "Have a nice / day" (2 renglones) → "Que tengas un / buen día".
 */
object LineSplitter {

    /**
     * @param translation traducción completa de la frase
     * @param weights largo (en caracteres) de cada renglón original
     * @param byCharacters true para idiomas sin espacios (chino, japonés): se reparte por caracteres
     */
    fun split(translation: String, weights: List<Int>, byCharacters: Boolean): List<String> {
        val lines = weights.size
        if (lines <= 1) return listOf(translation)

        val tokens: List<String> = if (byCharacters) {
            translation.filterNot { it.isWhitespace() }.map { it.toString() }
        } else {
            translation.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }
        val separator = if (byCharacters) "" else " "
        if (tokens.isEmpty()) return List(lines) { "" }

        val totalWeight = weights.sum().coerceAtLeast(1).toFloat()
        val totalLength = tokens.sumOf { it.length }.toFloat()

        // Límite acumulado (en caracteres de la traducción) donde termina cada renglón
        var cumulative = 0f
        val boundaries = weights.map { weight ->
            cumulative += weight / totalWeight * totalLength
            cumulative
        }

        val result = List(lines) { mutableListOf<String>() }
        var line = 0
        var consumed = 0f
        tokens.forEachIndexed { index, token ->
            val tokensLeft = tokens.size - index
            val linesAfterCurrent = lines - 1 - line
            // Pasar al siguiente renglón cuando la mitad de la palabra cruza el límite,
            // o cuando quedan justo las palabras necesarias para no dejar renglones vacíos.
            val crossesBoundary = consumed + token.length / 2f > boundaries[line]
            val mustAdvance = tokensLeft <= linesAfterCurrent
            if (line < lines - 1 && result[line].isNotEmpty() && (crossesBoundary || mustAdvance)) {
                line++
            }
            result[line] += token
            consumed += token.length
        }
        return result.map { it.joinToString(separator) }
    }
}
