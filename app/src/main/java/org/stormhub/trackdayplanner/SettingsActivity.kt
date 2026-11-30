package org.stormhub.trackdayplanner

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.stormhub.trackdayplanner.data.LanguageSettings
import org.stormhub.trackdayplanner.data.ThemeSettings
import org.stormhub.trackdayplanner.data.TrackdayRepository
import org.stormhub.trackdayplanner.reminder.SessionReminders
import org.stormhub.trackdayplanner.ui.SettingsScreen
import org.stormhub.trackdayplanner.ui.TyreTheme

/** Settings are saved as they are changed. [MainActivity] picks them up when the racer returns to it. */
class SettingsActivity : ComponentActivity() {
    private lateinit var repository: TrackdayRepository
    private var sessionReminders by mutableStateOf(false)

    /** Back from the phone's "Alarms & reminders" setting, where the racer was asked to allow exact alarms. */
    private val requestAlarmPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (SessionReminders.canScheduleExactAlarms(this)) {
            saveSessionReminders(true)
        } else {
            Toast.makeText(this, R.string.alarm_permission_needed, Toast.LENGTH_LONG).show()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.wrap(ThemeSettings.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = TrackdayRepository(this)
        val rule = repository.loadWetRule()
        val language = LanguageSettings.load(this)
        val theme = ThemeSettings.load(this)
        val lunchIcon = repository.loadLunchIcon()
        sessionReminders = repository.loadSessionReminders()
        val syncTarget = repository.loadSyncTarget()
        setContent {
            TyreTheme {
                SettingsScreen(
                    rule = rule,
                    language = language,
                    theme = theme,
                    lunchIcon = lunchIcon,
                    sessionReminders = sessionReminders,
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
                    onSessionRemindersChange = { enabled ->
                        if (enabled && !SessionReminders.canScheduleExactAlarms(this)) {
                            requestAlarmPermission.launch(SessionReminders.requestPermissionIntent(this))
                        } else {
                            saveSessionReminders(enabled)
                        }
                    },
                    onSyncTargetChange = repository::saveSyncTarget,
                    onLicenses = { startActivity(Intent(this, LicensesActivity::class.java)) },
                    onBack = ::finish,
                )
            }
        }
    }

    private fun saveSessionReminders(enabled: Boolean) {
        sessionReminders = enabled
        repository.saveSessionReminders(enabled)
        lifecycleScope.launch(Dispatchers.IO) { SessionReminders.schedule(applicationContext, repository.load()) }
    }
}
