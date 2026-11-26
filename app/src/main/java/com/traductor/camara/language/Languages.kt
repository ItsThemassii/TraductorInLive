package com.traductor.camara.language

import com.google.mlkit.nl.translate.TranslateLanguage
import java.text.Collator
import java.util.Locale

/** Alfabeto que el OCR necesita para leer un idioma. */
enum class OcrScript { LATIN, CHINESE, JAPANESE, KOREAN, DEVANAGARI }

/**
 * Idioma disponible en la app.
 * [script] es null cuando el idioma solo puede ser destino (el OCR no lee ese alfabeto).
 */
data class Language(
    val code: String,
    val name: String,
    val script: OcrScript?,
) {
    val canBeSource: Boolean get() = script != null

    /** Separador al unir renglones: chino y japonés no usan espacios entre palabras. */
    val lineSeparator: String
        get() = if (script == OcrScript.CHINESE || script == OcrScript.JAPANESE) "" else " "
}

object Languages {
    val ENGLISH = Language(TranslateLanguage.ENGLISH, "Inglés", OcrScript.LATIN)
    val SPANISH = Language(TranslateLanguage.SPANISH, "Español", OcrScript.LATIN)

    private val collator = Collator.getInstance(Locale.forLanguageTag("es"))

    /** Para agregar un idioma, añade una línea aquí. */
    val all: List<Language> = listOf(
        ENGLISH,
        SPANISH,
        Language(TranslateLanguage.FRENCH, "Francés", OcrScript.LATIN),
        Language(TranslateLanguage.GERMAN, "Alemán", OcrScript.LATIN),
        Language(TranslateLanguage.ITALIAN, "Italiano", OcrScript.LATIN),
        Language(TranslateLanguage.PORTUGUESE, "Portugués", OcrScript.LATIN),
        Language(TranslateLanguage.DUTCH, "Neerlandés", OcrScript.LATIN),
        Language(TranslateLanguage.JAPANESE, "Japonés", OcrScript.JAPANESE),
        Language(TranslateLanguage.CHINESE, "Chino", OcrScript.CHINESE),
        Language(TranslateLanguage.KOREAN, "Coreano", OcrScript.KOREAN),
        Language(TranslateLanguage.HINDI, "Hindi", OcrScript.DEVANAGARI),
        Language(TranslateLanguage.RUSSIAN, "Ruso", null),
        Language(TranslateLanguage.ARABIC, "Árabe", null),
    ).sortedWith(compareBy(collator) { it.name })

    val sources: List<Language> = all.filter { it.canBeSource }
    val targets: List<Language> = all

    fun byCode(code: String?): Language? = all.firstOrNull { it.code == code }
}
