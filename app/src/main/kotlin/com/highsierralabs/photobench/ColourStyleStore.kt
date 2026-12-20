package com.highsierralabs.photobench

import android.content.Context
import com.highsierralabs.photobench.ui.common.ColourStyle

/** The words the colours choice is stored under (v1.5). An unknown or missing word is the neutral style. */
object ColourStyles {
    fun word(style: ColourStyle): String = when (style) {
        ColourStyle.NEUTRAL -> "neutral"
        ColourStyle.PASTEL -> "pastel"
    }

    fun parse(word: String?): ColourStyle = ColourStyle.entries.firstOrNull { word(it) == word } ?: ColourStyle.NEUTRAL
}

/** Where the colours choice is kept between starts: the app's own preferences, nothing else. */
class ColourStyleStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): ColourStyle = ColourStyles.parse(runCatching { prefs.getString(KEY, null) }.getOrNull())

    fun save(style: ColourStyle) {
        prefs.edit().putString(KEY, ColourStyles.word(style)).apply()
    }

    companion object {
        const val FILE = "pb_app_view"
        const val KEY = "colours"
    }
}
