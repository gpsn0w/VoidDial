package com.gpsn0w.voiddial.core

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import java.util.Locale

/**
 * Two-language UI (English / Bulgarian). Backed by Compose state so the whole UI switches live.
 * 0 = follow the phone, 1 = English, 2 = Bulgarian.
 */
object Lang {
    private val bgState = mutableStateOf(Locale.getDefault().language == "bg")

    val bg: Boolean get() = bgState.value
    val locale: Locale get() = if (bg) Locale.forLanguageTag("bg") else Locale.ENGLISH

    fun init(ctx: Context) = apply(Prefs(ctx).language)

    fun apply(choice: Int) {
        bgState.value = when (choice) {
            1 -> false
            2 -> true
            else -> Locale.getDefault().language == "bg"
        }
    }
}

/** Picks the string for the current UI language. */
fun tr(en: String, bg: String): String = if (Lang.bg) bg else en
