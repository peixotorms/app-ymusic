package io.ymusic.ui

import androidx.compose.runtime.Composable
import io.ymusic.settings.AppSettings
import io.ymusic.settings.SettingsStore
import io.ymusic.settings.flow
import io.ymusic.settings.put
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.startup_failed
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** A message that is final text or a string resource still to resolve — read both in composition and
 *  off it (a notification). */
internal sealed interface UiText {
    class Plain(val text: String) : UiText
    class Resource(val res: StringResource, vararg val args: Any) : UiText
}

@Composable
internal fun UiText.resolve(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Resource -> stringResource(res, *args)
}

internal suspend fun UiText.load(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Resource -> getString(res, *args)
}

/** The app's one language. The engine reads it from the settings as the language to ask YouTube for. */
const val AppLanguage = "en"

/**
 * Makes English the platform's default locale, where compose-resources and the formatters read it, so
 * plurals, numbers and the layout direction match the text whatever the device's language. The system
 * resets it on a language change; the shell then calls this again.
 */
internal expect fun applyAppLocale()

/** [epochMs] as a wall-clock time of day in the short style ("11:45 PM"). */
internal expect fun formatTimeOfDay(epochMs: Long): String

/** The device's own UI language subtag ("vi"), whatever [applyAppLocale] set. */
internal expect fun systemLanguageTag(): String

/** Writes [AppLanguage] where the engine reads it. Shells call this before starting the engine. */
suspend fun ensureAppLanguage(settings: SettingsStore) {
    if (settings.flow(AppSettings.uiLanguage).value != AppLanguage) settings.put(AppSettings.uiLanguage, AppLanguage)
}

/** The shells' boot-failure line, shown when the app graph could not be built. */
@Composable
fun startupFailedMessage(detail: String): String = stringResource(Res.string.startup_failed, detail)
