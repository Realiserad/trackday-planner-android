package org.stormhub.trackdayplanner

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.stormhub.trackdayplanner.data.LanguageSettings
import org.stormhub.trackdayplanner.data.ThemeSettings
import org.stormhub.trackdayplanner.ui.LicensesScreen
import org.stormhub.trackdayplanner.ui.TyreTheme

/** Opened from the settings. */
class LicensesActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.wrap(ThemeSettings.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TyreTheme {
                LicensesScreen(onBack = ::finish)
            }
        }
    }
}
