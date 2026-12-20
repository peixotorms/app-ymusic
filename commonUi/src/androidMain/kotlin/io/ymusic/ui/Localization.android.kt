package io.ymusic.ui

import java.text.DateFormat
import java.util.Date
import java.util.Locale

// Read before the first applyAppLocale call replaces it.
private val systemDefault: Locale = Locale.getDefault()

internal actual fun applyAppLocale() {
    Locale.setDefault(Locale.forLanguageTag(AppLanguage))
}

internal actual fun systemLanguageTag(): String = systemDefault.language

internal actual fun formatTimeOfDay(epochMs: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(epochMs))
