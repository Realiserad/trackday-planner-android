package org.stormhub.trackdayplanner.ui

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.plan.Tyre
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TyreTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/**
 * Fixed colours so that rain and slicks look the same whatever the system theme. Lunch has no icon here; it is
 * chosen in the settings ([org.stormhub.trackdayplanner.model.LunchIcon]).
 */
data class TyreStyle(@StringRes val label: Int, val icon: String, val container: Color, val content: Color)

fun tyreStyle(tyre: Tyre?): TyreStyle = when (tyre) {
    Tyre.RAIN -> TyreStyle(R.string.tyre_rain, "🌧", Color(0xFF1E5AA8), Color.White)
    Tyre.SLICK -> TyreStyle(R.string.tyre_slick, "☀️", Color(0xFFFFC94A), Color(0xFF2B2100))
    Tyre.UNKNOWN -> TyreStyle(R.string.no_forecast, "📡", Color(0xFF9E9E9E), Color.Black)
    null -> TyreStyle(R.string.lunch, "", Color(0xFFE0E0E0), Color.Black)
}

fun groupColor(name: String): Color? = when (name.trim().lowercase(Locale.ROOT)) {
    "green", "grön" -> Color(0xFF2E7D32)
    "blue", "blå" -> Color(0xFF1565C0)
    "red", "röd" -> Color(0xFFC62828)
    "yellow", "gul" -> Color(0xFFF9A825)
    "orange" -> Color(0xFFEF6C00)
    "black", "svart" -> Color(0xFF212121)
    "white", "vit" -> Color(0xFFFAFAFA)
    "purple", "lila" -> Color(0xFF6A1B9A)
    else -> null
}

val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
/** Recreated on each use so that it follows the current language. */
val DATE_FORMAT: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault())

/** Formats a decimal number for the current language, e.g. "0.1" in English and "0,1" in Swedish. */
fun formatDecimal(value: Double): String = NumberFormat.getNumberInstance().apply {
    maximumFractionDigits = 3
    isGroupingUsed = false
}.format(value)
