package org.stormhub.trackdayplanner.data

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.util.Locale

/** The language of the app. [SYSTEM] follows the phone's language. */
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    SWEDISH("sv"),
}

/**
 * Stores the chosen language and applies it to the activity. The activity must be recreated for a change to
 * take effect.
 */
object LanguageSettings {
    private const val KEY = "language"

    fun load(context: Context): AppLanguage {
        val tag = prefs(context).getString(KEY, null)
        return AppLanguage.entries.find { it.tag == tag } ?: AppLanguage.SYSTEM
    }

    fun save(context: Context, language: AppLanguage) {
        prefs(context).edit().putString(KEY, language.tag).apply()
    }

    /** Returns [base] with its configuration set to the chosen language. Used in `attachBaseContext`. */
    fun wrap(base: Context): Context {
        val language = load(base)
        val locales = language.tag?.let { LocaleList(Locale.forLanguageTag(it)) }
            ?: Resources.getSystem().configuration.locales
        // Dates and numbers are formatted with the default locale.
        Locale.setDefault(locales[0])
        val config = Configuration(base.resources.configuration)
        config.setLocales(locales)
        return base.createConfigurationContext(config)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
}
