package org.stormhub.trackdayplanner.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

data class Trackday(
    val id: String,
    val name: String,
    val date: LocalDate,
    val latitude: Double,
    val longitude: Double,
    val groups: List<String>,
    val sessionMinutes: Int,
    val pauseMinutes: Int,
    val sessionsPerGroup: Int,
    val firstSession: LocalTime,
    val hasLunch: Boolean,
    val lunchTime: LocalTime,
    val lunchMinutes: Int,
    val selectedGroup: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("date", date.toString())
        .put("latitude", latitude)
        .put("longitude", longitude)
        .put("groups", JSONArray(groups))
        .put("sessionMinutes", sessionMinutes)
        .put("pauseMinutes", pauseMinutes)
        .put("sessionsPerGroup", sessionsPerGroup)
        .put("firstSession", firstSession.toString())
        .put("hasLunch", hasLunch)
        .put("lunchTime", lunchTime.toString())
        .put("lunchMinutes", lunchMinutes)
        .put("selectedGroup", selectedGroup ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject): Trackday {
            val groups = o.getJSONArray("groups")
            return Trackday(
                id = o.getString("id"),
                name = o.getString("name"),
                date = LocalDate.parse(o.getString("date")),
                latitude = o.getDouble("latitude"),
                longitude = o.getDouble("longitude"),
                groups = List(groups.length()) { groups.getString(it) },
                sessionMinutes = o.getInt("sessionMinutes"),
                pauseMinutes = o.getInt("pauseMinutes"),
                sessionsPerGroup = o.getInt("sessionsPerGroup"),
                firstSession = LocalTime.parse(o.getString("firstSession")),
                hasLunch = o.getBoolean("hasLunch"),
                lunchTime = LocalTime.parse(o.getString("lunchTime")),
                lunchMinutes = o.getInt("lunchMinutes"),
                selectedGroup = if (o.isNull("selectedGroup")) null else o.getString("selectedGroup"),
            )
        }
    }
}

/**
 * When the track counts as wet: rain at or above [thresholdMmPerHour] during a session, or water still on the
 * track from earlier rain of at least that rate. How fast it dries is in [org.stormhub.trackdayplanner.plan.TrackDrying].
 */
data class WetRule(
    val thresholdMmPerHour: Double = 0.5,
)

/** The icon shown on the lunch card, chosen in the settings. */
enum class LunchIcon(val emoji: String) {
    COFFEE("☕"),
    MEAT("🍖"),
    SOUP("🍲"),
    SALAD("🥗"),
}
