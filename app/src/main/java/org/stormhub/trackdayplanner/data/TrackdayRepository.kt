package org.stormhub.trackdayplanner.data

import android.content.Context
import org.stormhub.trackdayplanner.BuildConfig
import org.json.JSONArray
import org.stormhub.trackdayplanner.model.LunchIcon
import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.model.WetRule
import org.stormhub.trackdayplanner.sync.PatchbinTarget
import java.io.File

class TrackdayRepository(context: Context) {
    private val file = File(context.filesDir, "trackdays.json")
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): List<Trackday> {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        return List(array.length()) { Trackday.fromJson(array.getJSONObject(it)) }
    }

    fun save(trackdays: List<Trackday>) {
        val array = JSONArray()
        trackdays.forEach { array.put(it.toJson()) }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(file)
    }

    fun loadWetRule(): WetRule {
        val default = WetRule()
        return WetRule(
            thresholdMmPerHour = prefs.getString("thresholdMmPerHour", null)?.toDoubleOrNull() ?: default.thresholdMmPerHour,
        )
    }

    fun saveWetRule(rule: WetRule) {
        prefs.edit()
            .remove("dryingMinutes")
            .putString("thresholdMmPerHour", rule.thresholdMmPerHour.toString())
            .apply()
    }

    fun loadLunchIcon(): LunchIcon =
        LunchIcon.entries.find { it.name == prefs.getString("lunchIcon", null) } ?: LunchIcon.COFFEE

    fun saveLunchIcon(icon: LunchIcon) {
        prefs.edit().putString("lunchIcon", icon.name).apply()
    }

    /** Whether to beep and vibrate before the racer's sessions. Off by default. */
    fun loadSessionReminders(): Boolean = prefs.getBoolean("sessionReminders", false)

    fun saveSessionReminders(enabled: Boolean) {
        prefs.edit().putBoolean("sessionReminders", enabled).apply()
    }

    /**
     * The patch request on pr.pico.sh the trackdays are kept in, or null to keep them only on the phone. Until one
     * is set in the settings, it is the one in `sync-location.txt` when the app was built.
     */
    fun loadSyncTarget(): PatchbinTarget? =
        PatchbinTarget.parse(prefs.getString("syncTarget", null) ?: BuildConfig.DEFAULT_SYNC_LOCATION)

    fun saveSyncTarget(target: PatchbinTarget?) {
        prefs.edit().putString("syncTarget", target?.toString() ?: "").apply()
    }
}
