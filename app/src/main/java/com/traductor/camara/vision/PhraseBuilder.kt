package com.traductor.camara.vision

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Un renglón leído por el OCR con su posición en pantalla. */
internal data class LineInfo(val text: String, val geometry: LineGeometry)

/**
 * Arma las frases a partir de la posición de los renglones, en lugar de usar los bloques
 * de ML Kit, que cambian de una lectura a otra (a veces un letrero sale en 1 bloque,
 * a veces en 2 o 4, o con los renglones desordenados) y hacían cambiar la traducción.
 *
 * Algoritmo:
 * 1. Dos renglones son de la misma frase si tienen un tamaño de letra parecido y están
 *    uno debajo del otro (alineados) o uno al lado del otro en la misma fila.
 * 2. Cada grupo se ordena como se lee: filas de arriba a abajo, y cada fila de izquierda a derecha.
 * 3. El grupo se corta en frases donde un renglón termina en . ! ? o donde empieza
 *    claramente otra oración (útil en listas, donde cada renglón es independiente).
 */
internal object PhraseBuilder {

    private val CONNECTORS = setOf(
        "a", "an", "the", "to", "of", "and", "or", "in", "on", "at", "for", "with", "by",
        "my", "your", "our", "their", "his", "her", "is", "are", "was", "be", "not", "no",
    )

    fun build(lines: List<LineInfo>, endings: Set<Char>): List<List<LineInfo>> {
        val parent = IntArray(lines.size) { it }
        fun root(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }
        for (i in lines.indices) {
            for (j in i + 1 until lines.size) {
                if (related(lines[i], lines[j])) parent[root(i)] = root(j)
            }
        }

        return lines.indices
            .groupBy(::root)
            .values
            .map { indices -> readingOrder(indices.map { lines[it] }) }
            .flatMap { splitIntoSentences(it, endings) }
    }

    private fun related(a: LineInfo, b: LineInfo): Boolean {
        val ha = a.geometry.height
        val hb = b.geometry.height
        if (ha <= 0f || hb <= 0f) return false
        val ratio = ha / hb
        if (ratio < 0.6f || ratio > 1.67f) return false
        val h = (ha + hb) / 2f
        val ra = a.geometry.bounds
        val rb = b.geometry.bounds

        // Misma fila: el OCR a veces parte un renglón en dos trozos
        if (abs(a.geometry.centerY - b.geometry.centerY) < h * 0.5f) {
            val gap = max(ra.left, rb.left) - min(ra.right, rb.right)
            return gap < h * 1.2f
        }

        // Uno debajo del otro, con poco espacio entre ellos y alineados horizontalmente
        val (upper, lower) = if (ra.centerY() < rb.centerY()) ra to rb else rb to ra
        val verticalGap = lower.top - upper.bottom
        if (verticalGap > h * 0.9f || verticalGap < -h * 0.5f) return false
        val overlap = min(ra.right, rb.right) - max(ra.left, rb.left)
        return overlap > min(ra.width(), rb.width()) * 0.25f
    }

    /** Ordena como se lee: filas de arriba a abajo, cada fila de izquierda a derecha. */
    private fun readingOrder(group: List<LineInfo>): List<LineInfo> {
        if (group.size <= 1) return group
        val rowTolerance = group.map { it.geometry.height }.sorted()[group.size / 2] * 0.5f
        val rows = mutableListOf<MutableList<LineInfo>>()
        for (line in group.sortedBy { it.geometry.centerY }) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.first().geometry.centerY - line.geometry.centerY) < rowTolerance) {
                row += line
            } else {
                rows += mutableListOf(line)
            }
        }
        return rows.flatMap { row -> row.sortedBy { it.geometry.bounds.left } }
    }

    private fun splitIntoSentences(lines: List<LineInfo>, endings: Set<Char>): List<List<LineInfo>> {
        val sentences = mutableListOf<List<LineInfo>>()
        var current = mutableListOf<LineInfo>()
        val fullWidth = lines.maxOfOrNull { it.geometry.width } ?: 0f
        lines.forEachIndexed { index, line ->
            // Un renglón que llega casi al borde es texto corrido (párrafo): la oración sigue
            // en el siguiente aunque empiece con mayúscula ("…of the Inkas / Empire.")
            val previousIsFull = current.isNotEmpty() && current.last().geometry.width >= fullWidth * 0.8f
            if (current.isNotEmpty() && !previousIsFull && startsNewSentence(current.last().text, line.text)) {
                sentences += current
                current = mutableListOf()
            }
            current += line
            val endsSentence = line.text.trimEnd().lastOrNull() in endings
            if (endsSentence || index == lines.lastIndex) {
                sentences += current
                current = mutableListOf()
            }
        }
        if (current.isNotEmpty()) sentences += current
        return sentences
    }

    /**
     * Empieza otra oración si el renglón nuevo comienza con mayúscula y el anterior
     * no está todo en mayúsculas (letreros) ni termina en algo que pide continuación.
     */
    private fun startsNewSentence(previous: String, next: String): Boolean {
        val firstLetter = next.trimStart().firstOrNull { it.isLetter() } ?: return false
        if (!firstLetter.isUpperCase()) return false
        val letters = previous.filter { it.isLetter() }
        if (letters.isNotEmpty() && letters.all { it.isUpperCase() }) return false
        val trimmed = previous.trimEnd()
        if (trimmed.lastOrNull() in setOf(',', ';', ':', '-', '–', '&')) return false
        val lastWord = trimmed.substringAfterLast(' ').lowercase().filter { it.isLetter() }
        return lastWord !in CONNECTORS
    }
}
