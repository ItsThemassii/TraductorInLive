package com.traductor.camara.language

import android.content.Context

/** Recuerda los idiomas elegidos entre sesiones. */
class LanguagePreferences(context: Context) {

    private val prefs = context.getSharedPreferences("idiomas", Context.MODE_PRIVATE)

    var source: Language
        get() = Languages.byCode(prefs.getString(KEY_SOURCE, null))
            ?.takeIf { it.canBeSource }
            ?: Languages.ENGLISH
        set(value) = prefs.edit().putString(KEY_SOURCE, value.code).apply()

    var target: Language
        get() = Languages.byCode(prefs.getString(KEY_TARGET, null)) ?: Languages.SPANISH
        set(value) = prefs.edit().putString(KEY_TARGET, value.code).apply()

    private companion object {
        const val KEY_SOURCE = "origen"
        const val KEY_TARGET = "destino"
    }
}
