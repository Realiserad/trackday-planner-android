package org.stormhub.trackdayplanner.data

import androidx.annotation.DrawableRes
import org.stormhub.trackdayplanner.R
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A photo of a track. Photos from Wikimedia Commons have an [author] and a [license] and are credited under About
 * in the settings; photos without them were supplied by the developer.
 */
data class TrackPhoto(@DrawableRes val drawable: Int, val author: String? = null, val license: String? = null)

data class Track(val name: String, val latitude: Double, val longitude: Double, val photo: TrackPhoto? = null)

/** Coordinates from OpenStreetMap. */
val KNOWN_TRACKS = listOf(
    Track("Anderstorp Raceway", 57.2638, 13.6022),
    Track("Arctic Circle Raceway", 66.4196, 14.4440),
    Track("Botniaring", 62.6229, 22.0296),
    Track("Falkenbergs Motorbana", 56.9755, 12.5680, TrackPhoto(R.drawable.track_falkenberg, "Green Yoshi", "CC BY 3.0")),
    Track("Gelleråsen Arena", 59.3825, 14.5144, TrackPhoto(R.drawable.track_gellerasen, "Adville", "CC BY-SA 4.0")),
    Track("Kinnekulle Ring", 58.5463, 13.4018, TrackPhoto(R.drawable.track_kinnekulle)),
    Track("KymiRing", 60.8810, 26.4791),
    Track("Mantorp Park", 58.3706, 15.2855, TrackPhoto(R.drawable.track_mantorp, "Patrick Strandberg", "CC BY-SA 2.0")),
    Track("Padborg Park", 54.8684, 9.2740, TrackPhoto(R.drawable.track_padborg, "Harald Gallinnis", "CC0")),
    Track("Ring Knutstorp", 55.9875, 13.1153),
    Track("Rudskogen Motorsenter", 59.3676, 11.2603, TrackPhoto(R.drawable.track_rudskogen, "L.C. Nøttaasen", "CC BY 2.0")),
    Track("Sturup Raceway", 55.5312, 13.3568, TrackPhoto(R.drawable.track_sturup, "Jorchr", "CC BY-SA 3.0")),
    Track("Vålerbanen", 60.7049, 11.8106),
)

/**
 * Asphalt and a kerb (at Monaco, but it could be any track), for trackdays that aren't at a built-in track with a
 * photo of its own.
 */
val GENERIC_TRACK_PHOTO = TrackPhoto(R.drawable.track_generic, "crash71100", "CC0")

/** How close a trackday must be to a built-in track to get its photo. */
const val PHOTO_RADIUS_KM = 3.0

/** The photo of the built-in track at the given place, or [GENERIC_TRACK_PHOTO]. */
fun trackPhoto(latitude: Double, longitude: Double): TrackPhoto =
    KNOWN_TRACKS
        .filter { it.photo != null && distanceKm(latitude, longitude, it.latitude, it.longitude) <= PHOTO_RADIUS_KM }
        .minByOrNull { distanceKm(latitude, longitude, it.latitude, it.longitude) }
        ?.photo ?: GENERIC_TRACK_PHOTO

/** How close a saved trackday must be to the phone to count as "found". */
const val SEARCH_RADIUS_KM = 50.0

fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}
