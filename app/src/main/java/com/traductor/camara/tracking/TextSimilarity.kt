package com.traductor.camara.tracking

import kotlin.math.max

/** Parecido entre dos textos (1 = iguales, 0 = nada en común), tolerante a errores del OCR. */
object TextSimilarity {

    fun of(a: String, b: String): Float {
        if (a == b) return 1f
        val x = a.lowercase().take(MAX_LENGTH)
        val y = b.lowercase().take(MAX_LENGTH)
        val longest = max(x.length, y.length)
        if (longest == 0) return 1f
        return 1f - levenshtein(x, y).toFloat() / longest
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    private const val MAX_LENGTH = 120
}
