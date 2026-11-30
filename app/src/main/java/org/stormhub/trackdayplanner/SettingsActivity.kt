package org.stormhub.trackdayplanner

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.stormhub.trackdayplanner.data.LanguageSettings
import org.stormhub.trackdayplanner.data.ThemeSettings
import org.stormhub.trackdayplanner.data.TrackdayRepository
import org.stormhub.trackdayplanner.ui.SettingsScreen
import org.stormhub.trackdayplanner.ui.TyreTheme

/** Settings are saved as they are changed. [MainActivity] picks them up when the racer returns to it. */
class SettingsActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.wrap(ThemeSettings.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = TrackdayRepository(this)
        val rule = repository.loadWetRule()
        val language = LanguageSettings.load(this)
        val theme = ThemeSettings.load(this)
        val lunchIcon = repository.loadLunchIcon()
        val syncTarget = repository.loadSyncTarget()
        setContent {
            TyreTheme {
                SettingsScreen(
                    rule = rule,
                    language = language,
                    theme = theme,
                    lunchIcon = lunchIcon,
                    syncTarget = syncTarget,
                    onRuleChange = repository::saveWetRule,
                    onLanguageChange = {
                        LanguageSettings.save(this, it)
                        recreate()
                    },
                    onThemeChange = {
                        ThemeSettings.save(this, it)
                        recreate()
                    },
                    onLunchIconChange = repository::saveLunchIcon,
                    onSyncTargetChange = repository::saveSyncTarget,
                    onLicenses = { startActivity(Intent(this, LicensesActivity::class.java)) },
                    onBack = ::finish,
                )
            }
        }
    }
}
