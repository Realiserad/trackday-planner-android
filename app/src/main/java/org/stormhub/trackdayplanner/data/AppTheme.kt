package org.stormhub.trackdayplanner.data

import android.content.Context
import android.content.res.Configuration

/** Light or dark colours. [SYSTEM] follows the phone's setting. */
enum class AppTheme(val nightMode: Int?) {
    DARK(Configuration.UI_MODE_NIGHT_YES),
    LIGHT(Configuration.UI_MODE_NIGHT_NO),
    SYSTEM(null),
}

/**
 * Stores the chosen theme and applies it to the activity. The activity must be recreated for a change to take
 * effect.
 */
object ThemeSettings {
    private const val KEY = "theme"

    fun load(context: Context): AppTheme =
        AppTheme.entries.find { it.name == prefs(context).getString(KEY, null) } ?: AppTheme.SYSTEM

    fun save(context: Context, theme: AppTheme) {
        prefs(context).edit().putString(KEY, theme.name).apply()
    }

    /**
     * Returns [base] with its night mode set to the chosen theme, so that `isSystemInDarkTheme()`, the system bar
     * icons and `values-night` resources follow it. Used in `attachBaseContext`.
     */
    fun wrap(base: Context): Context {
        val nightMode = load(base).nightMode ?: return base
        val config = Configuration(base.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        return base.createConfigurationContext(config)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
}
