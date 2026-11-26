package com.traductor.camara.tracking

/**
 * Evita que la traducción cambie por errores sueltos del OCR.
 *
 * El OCR lee la misma frase de formas un poco distintas en cada fotograma
 * ("JUST A WISH", "JUST A WISA", "UST A WISH"...). Cada lectura distinta daría
 * una traducción distinta y el texto en pantalla "bailaría".
 *
 * Algoritmo de votación:
 * 1. Las lecturas parecidas (≥ 70 %) se agrupan como la misma frase.
 * 2. Cada fotograma, cada lectura vista suma un voto; los votos viejos pierden peso.
 * 3. Se muestra la lectura con más votos, y solo se cambia a otra cuando
 *    la supera con claridad (histéresis), no por una lectura aislada.
 */
class PhraseStabilizer {

    private class Cluster(var shown: String) {
        val votes = HashMap<String, Float>()
        val weights = HashMap<String, List<Int>>()
        var lastSeenFrame = 0L
    }

    private val clusters = mutableListOf<Cluster>()
    private val assignment = HashMap<String, Cluster>()
    private var frame = 0L

    /** Llamar una vez por lectura del OCR, antes de [observe]. */
    fun beginFrame() {
        frame++
        clusters.forEach { cluster ->
            cluster.votes.replaceAll { _, score -> score * DECAY }
            cluster.votes.entries.removeAll { it.value < MIN_VOTE && it.key != cluster.shown }
        }
        val expired = clusters.filter { frame - it.lastSeenFrame > FORGET_AFTER_FRAMES }
        if (expired.isNotEmpty()) {
            clusters.removeAll(expired.toSet())
            assignment.values.removeAll(expired.toSet())
        }
    }

    /** Registra una lectura de frase (una vez por frase distinta en el fotograma). */
    fun observe(reading: String, lineWeights: List<Int>) {
        val cluster = assignment[reading] ?: findOrCreate(reading).also { assignment[reading] = it }
        cluster.votes[reading] = (cluster.votes[reading] ?: 0f) + 1f
        cluster.weights[reading] = lineWeights
        cluster.lastSeenFrame = frame

        val best = cluster.votes.maxByOrNull { it.value } ?: return
        val shownScore = cluster.votes[cluster.shown] ?: 0f
        if (best.key != cluster.shown && best.value > shownScore + HYSTERESIS) {
            cluster.shown = best.key
        }
    }

    /** Lectura estable (la más votada) para una lectura dada, con el largo de sus renglones. */
    fun stable(reading: String): Pair<String, List<Int>>? {
        val cluster = assignment[reading] ?: return null
        val weights = cluster.weights[cluster.shown] ?: return null
        return cluster.shown to weights
    }

    fun clear() {
        clusters.clear()
        assignment.clear()
    }

    /** Busca el grupo con alguna variante parecida a la lectura (no solo la mostrada). */
    private fun findOrCreate(reading: String): Cluster {
        var best: Cluster? = null
        var bestScore = 0f
        for (cluster in clusters) {
            val score = cluster.votes.keys.plus(cluster.shown).maxOf { TextSimilarity.of(it, reading) }
            if (score > bestScore) {
                bestScore = score
                best = cluster
            }
        }
        return best?.takeIf { bestScore >= SAME_PHRASE } ?: Cluster(reading).also { clusters += it }
    }

    private companion object {
        /** Parecido mínimo para considerar dos lecturas como la misma frase. */
        const val SAME_PHRASE = 0.7f

        /** Peso que conserva un voto en cada lectura nueva. */
        const val DECAY = 0.85f

        /** Ventaja en votos que necesita otra lectura para reemplazar a la mostrada. */
        const val HYSTERESIS = 1.5f

        const val MIN_VOTE = 0.05f
        const val FORGET_AFTER_FRAMES = 40L
    }
}
