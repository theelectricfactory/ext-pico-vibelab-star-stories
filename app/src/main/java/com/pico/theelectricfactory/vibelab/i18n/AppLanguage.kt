package com.pico.theelectricfactory.vibelab.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/*
 * The app's own language, independent of the device's: English (the default) or Simplified
 * Chinese. Only the interface's words change with it; images, 3D assets and audio do not.
 *
 * Until the user picks one in Settings, the app follows the device: Chinese if the device is in
 * Chinese, otherwise English. Their pick is saved and wins from then on.
 *
 * It switches at once, without restarting anything: it is Compose state ([AppLanguageSetting.current]),
 * and every text and text style reads it directly, through [tr] (strings.xml), the theme's styles
 * or the session (constellation texts). An Android locale change would instead recreate the
 * activity, and with it the whole experience.
 *
 * Read directly, not handed down as a CompositionLocal: every panel is its own composition (an
 * AttachmentPanel is a ComposeView of its own), and a change of a local provided above them did
 * not reach the Settings panel's. A state read invalidates whichever composition made it.
 */

/** The languages the interface is written in. [tag] is what is saved. */
enum class AppLanguage(val tag: String, val locale: Locale) {
    English("en", Locale.ENGLISH),
    Chinese("zh", Locale.SIMPLIFIED_CHINESE);

    companion object {
        fun fromTag(tag: String?): AppLanguage? = entries.firstOrNull { it.tag == tag }

        /** The language for a device in [deviceLanguage] (an ISO 639 code): Chinese for any "zh", else English. */
        fun forDevice(deviceLanguage: String): AppLanguage = if (deviceLanguage.equals("zh", ignoreCase = true)) Chinese else English
    }
}

/** The current language, and the user's saved pick. Main thread only, like any Compose state. */
object AppLanguageSetting {
    var current by mutableStateOf(AppLanguage.English)
        private set

    /**
     * Reads the saved pick, or follows the device if there is none. Call once, before any UI: the
     * Application does.
     */
    fun load(context: Context) {
        val saved = prefs(context).getString(KEY, null)
        current = AppLanguage.fromTag(saved) ?: AppLanguage.forDevice(deviceLanguage(context))
    }

    /**
     * The app's resources in the [current] language, for [tr]. Reads [current], so a composition
     * calling this is recomposed when the language changes. Main thread.
     */
    fun resources(context: Context): Resources {
        val language = current
        cached?.let { (l, r) -> if (l == language) return r }
        val app = context.applicationContext
        val config = Configuration(app.resources.configuration).apply { setLocale(language.locale) }
        return app.createConfigurationContext(config).resources.also { cached = language to it }
    }

    private var cached: Pair<AppLanguage, Resources>? = null

    /** The user's pick, in Settings: applied at once, and saved. */
    fun choose(context: Context, language: AppLanguage) {
        current = language
        prefs(context).edit().putString(KEY, language.tag).apply()
    }

    /** The app's configured language before ours: the device's, or a per-app language set in the system. */
    private fun deviceLanguage(context: Context): String =
        context.applicationContext.resources.configuration.locales.get(0)?.language ?: ""

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "settings"
    private const val KEY = "language"
}

/** A string from strings.xml, in the app's language. */
@Composable
@ReadOnlyComposable
fun tr(@StringRes id: Int): String = AppLanguageSetting.resources(LocalContext.current).getString(id)

/** A string from strings.xml with its `%1$s`… filled in, in the app's language. */
@Composable
@ReadOnlyComposable
fun tr(@StringRes id: Int, vararg args: Any): String = AppLanguageSetting.resources(LocalContext.current).getString(id, *args)
