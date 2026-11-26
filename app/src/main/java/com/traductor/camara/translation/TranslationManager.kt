package com.traductor.camara.translation

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.traductor.camara.language.Language
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Traduce en el dispositivo (ML Kit) sin bloquear la cámara.
 *
 * Antes de traducir, decide si vale la pena:
 * 1. [TextFilter]: descarta marcas, enlaces y texto sin palabras.
 * 2. Detección de idioma: descarta texto que ya está en el idioma de destino
 *    (por ejemplo, botones en español de una página) o claramente en otro idioma.
 * 3. Después de traducir, descarta resultados iguales al original.
 *
 * Los textos descartados se guardan como [SKIP] para no volver a analizarlos.
 */
class TranslationManager(
    private val scope: CoroutineScope,
    private val onTranslated: () -> Unit,
) {
    @Volatile
    private var translator: Translator? = null

    @Volatile
    private var sourceCode: String = ""

    @Volatile
    private var targetCode: String = ""

    @Volatile
    private var skipBrands = true

    @Volatile
    private var skipOtherLanguages = true

    /** Aplica los filtros elegidos en Ajustes y descarta lo ya calculado con los anteriores. */
    fun setFilters(skipBrandsAndLinks: Boolean, skipTextNotInSource: Boolean) {
        if (skipBrands == skipBrandsAndLinks && skipOtherLanguages == skipTextNotInSource) return
        skipBrands = skipBrandsAndLinks
        skipOtherLanguages = skipTextNotInSource
        generation.incrementAndGet()
        cache.clear()
        inFlight.clear()
    }

    private val languageIdentifier = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.3f).build()
    )
    private val cache = ConcurrentHashMap<String, String>()
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val generation = AtomicInteger(0)

    /** Cambia el par de idiomas y descarga los modelos si hace falta (solo la primera vez). */
    suspend fun setLanguages(source: Language, target: Language) {
        generation.incrementAndGet()
        translator?.close()
        cache.clear()
        inFlight.clear()
        sourceCode = source.code
        targetCode = target.code

        val client = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(source.code)
                .setTargetLanguage(target.code)
                .build()
        )
        translator = client
        client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
    }

    /** Traducción en caché: texto traducido, [SKIP] si no se debe mostrar, o null si aún no está. */
    fun cached(text: String): String? = cache[text]

    /** Pide la traducción de [text] si no está en caché ni en curso. */
    fun request(text: String) {
        val client = translator ?: return
        if (cache.containsKey(text)) return
        if (!TextFilter.shouldTranslate(text, skipBrands)) {
            cache[text] = SKIP
            return
        }
        if (!inFlight.add(text)) return
        val requestGeneration = generation.get()

        scope.launch {
            try {
                val result = if (skipOtherLanguages && isNotSourceLanguage(text)) {
                    SKIP
                } else {
                    val translated = client.translate(text).await()
                    if (TextFilter.isRedundant(text, translated)) SKIP else translated
                }
                if (requestGeneration == generation.get()) {
                    if (cache.size > MAX_CACHE) cache.clear()
                    cache[text] = result
                    onTranslated()
                }
            } catch (_: Exception) {
                // Si falla, se vuelve a intentar cuando el texto aparezca otra vez.
            } finally {
                inFlight.remove(text)
            }
        }
    }

    /**
     * Traducción cuidadosa para el modo Foto (espera el resultado).
     * - Los textos TODO EN MAYÚSCULAS se traducen en minúsculas normales (el traductor
     *   se equivoca mucho más con mayúsculas) y el resultado se devuelve en mayúsculas.
     * @param applyFilters false cuando el usuario corrigió el texto a mano: se traduce siempre.
     * @return la traducción, o [SKIP] si no hace falta mostrarla.
     */
    suspend fun translateCarefully(text: String, applyFilters: Boolean): String {
        val client = translator ?: throw IllegalStateException("El traductor no está listo")
        if (applyFilters) {
            if (!TextFilter.shouldTranslate(text, skipBrands)) return SKIP
            if (skipOtherLanguages && isNotSourceLanguage(text)) return SKIP
        }
        val shouting = isMostlyUppercase(text)
        val prepared = if (shouting) sentenceCase(text) else text
        var translated = client.translate(prepared).await()
        if (shouting) translated = translated.uppercase(Locale.forLanguageTag(targetCode))
        if (applyFilters && TextFilter.isRedundant(text, translated)) return SKIP
        return translated
    }

    private fun isMostlyUppercase(text: String): Boolean {
        val letters = text.filter { it.isLetter() && (it.isUpperCase() || it.isLowerCase()) }
        if (letters.length < 4) return false
        return letters.count { it.isUpperCase() } >= letters.length * 0.8f
    }

    /** "A GOAL WITHOUT A PLAN. IS JUST" → "A goal without a plan. Is just" */
    private fun sentenceCase(text: String): String {
        val locale = Locale.forLanguageTag(sourceCode)
        val lower = text.lowercase(locale)
        val builder = StringBuilder(lower.length)
        var capitalizeNext = true
        lower.forEach { char ->
            if (capitalizeNext && char.isLetter()) {
                builder.append(char.titlecase(locale))
                capitalizeNext = false
            } else {
                builder.append(char)
            }
            if (char in SENTENCE_END) capitalizeNext = true
        }
        var result = builder.toString()
        if (sourceCode == "en") result = result.replace(Regex("\\bi\\b"), "I")
        return result
    }

    /**
     * true si el texto ya está en el idioma de destino, o con mucha seguridad en otro idioma
     * distinto del de origen. Los textos cortos o dudosos ("und") sí se traducen.
     */
    private suspend fun isNotSourceLanguage(text: String): Boolean {
        val best = languageIdentifier.identifyPossibleLanguages(text).await()
            .maxByOrNull { it.confidence } ?: return false
        val language = best.languageTag.substringBefore('-')
        if (language == UNDETERMINED_LANGUAGE) return false
        if (language == sourceCode) return false
        if (language == targetCode && best.confidence >= 0.5f) return true
        return best.confidence >= 0.85f
    }

    fun close() {
        translator?.close()
        translator = null
        languageIdentifier.close()
    }

    companion object {
        /** Marca para textos que no se deben mostrar. */
        const val SKIP = ""
        private const val MAX_CACHE = 1000

        /** Código que usa ML Kit cuando no puede identificar el idioma. */
        private const val UNDETERMINED_LANGUAGE = "und"

        private val SENTENCE_END = setOf('.', '!', '?', '…', '¡', '¿')
    }
}
