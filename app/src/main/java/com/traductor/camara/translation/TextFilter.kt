package com.traductor.camara.translation

import java.text.Normalizer

/**
 * Decide qué texto vale la pena traducir, para no llenar la pantalla de cuadros inútiles:
 * - Omite direcciones web, correos, @usuarios y #hashtags.
 * - Omite nombres de marcas y servicios (Facebook, YouTube...), que no se traducen.
 * - Omite traducciones que quedan iguales al original (por ejemplo "Compartir" → "Compartir").
 */
object TextFilter {

    private val webLike = Regex(
        """(https?://|www\.)\S+|\S+@\S+\.\S+|[#@][\p{L}\d_]+|\b[\p{L}\d-]+(\.[\p{L}\d-]+)*\.(com|net|org|top|io|app|co|es|mx|ar|info|gov|edu|dev|me|tv|ly)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val word = Regex("""\p{L}+""")
    private val marks = Regex("""\p{M}+""")

    /** Marcas, redes sociales y términos técnicos que se dejan tal cual. Añade aquí más si hace falta. */
    private val brands = setOf(
        // Redes y servicios
        "facebook", "youtube", "instagram", "tiktok", "whatsapp", "google", "pinterest", "tumblr",
        "twitter", "netflix", "amazon", "spotify", "linkedin", "snapchat", "telegram", "reddit",
        "discord", "twitch", "gmail", "paypal", "ebay", "uber", "airbnb", "wikipedia", "yahoo",
        "bing", "outlook", "messenger", "threads", "skype", "dropbox", "shein", "temu", "aliexpress",
        "mercadolibre", "chatgpt", "openai", "claude", "gemini", "copilot",
        // Tecnología
        "apple", "iphone", "ipad", "macbook", "imac", "airpods", "samsung", "galaxy", "microsoft",
        "windows", "android", "chrome", "firefox", "safari", "xiaomi", "redmi", "huawei", "motorola",
        "sony", "playstation", "xbox", "nintendo", "intel", "nvidia", "amd", "dell", "lenovo", "asus",
        "acer", "oppo", "vivo", "realme", "oneplus", "honor", "tesla",
        "wifi", "bluetooth", "usb", "hdmi", "pdf", "gps",
        // Consumo y moda
        "nike", "adidas", "puma", "reebok", "starbucks", "mcdonalds", "mcdonald", "kfc", "disney",
        "marvel", "pixar", "pepsi", "cocacola", "toyota", "honda", "bmw", "ford", "visa", "mastercard",
        "zara", "ikea", "walmart", "costco",
    )

    /**
     * true si el texto tiene algo que traducir además de símbolos
     * (y, si [ignoreBrandsAndLinks], además de marcas y enlaces).
     */
    fun shouldTranslate(text: String, ignoreBrandsAndLinks: Boolean = true): Boolean {
        val cleaned = if (ignoreBrandsAndLinks) webLike.replace(text, " ") else text
        val meaningfulLetters = word.findAll(cleaned)
            .map { normalize(it.value) }
            .filterNot { ignoreBrandsAndLinks && it in brands }
            .sumOf { it.length }
        return meaningfulLetters >= 2
    }

    /** true si la traducción dice lo mismo que el original (ignorando mayúsculas, tildes y signos). */
    fun isRedundant(original: String, translation: String): Boolean =
        normalize(original) == normalize(translation)

    private fun normalize(text: String): String =
        marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
            .lowercase()
            .filter { it.isLetterOrDigit() }
}
