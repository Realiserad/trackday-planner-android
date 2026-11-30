package org.stormhub.trackdayplanner.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.stormhub.trackdayplanner.ForecastState
import org.stormhub.trackdayplanner.MainViewModel
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.data.trackPhoto
import org.stormhub.trackdayplanner.model.LunchIcon
import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.plan.PlanRow
import org.stormhub.trackdayplanner.plan.Tyre
import org.stormhub.trackdayplanner.plan.TyrePlanner
import org.stormhub.trackdayplanner.schedule.LunchBreak
import org.stormhub.trackdayplanner.schedule.Session
import org.stormhub.trackdayplanner.schedule.Slot
import org.stormhub.trackdayplanner.weather.WeatherHttpException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(vm: MainViewModel, trackdayId: String, onBack: () -> Unit, onEdit: (Trackday) -> Unit) {
    val trackdays by vm.trackdays.collectAsStateWithLifecycle()
    val forecasts by vm.forecasts.collectAsStateWithLifecycle()
    val rule by vm.wetRule.collectAsStateWithLifecycle()
    val lunchIcon by vm.lunchIcon.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val td = trackdays.find { it.id == trackdayId } ?: return
    var confirmDelete by remember { mutableStateOf(false) }
    val now by currentMinute()

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(td.id, td.latitude, td.longitude) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.loadForecast(td)
                delay(FORECAST_REFRESH_MILLIS)
            }
        }
    }
    val forecastState = forecasts[td.id]
    val listState = rememberLazyListState()
    val headerVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    LightStatusBarIcons(headerVisible)

    Scaffold(contentWindowInsets = WindowInsets.navigationBars) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    TrackHeader(td, onBack) {
                        val stale = forecastState as? ForecastState.Loaded
                        if (stale?.updateError != null) {
                            if (stale.updating) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.error, strokeWidth = 2.dp)
                                }
                            } else {
                                IconButton(onClick = { vm.loadForecast(td) }) {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = stringResource(R.string.forecast_outdated),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        val context = LocalContext.current
                        IconButton(onClick = { context.navigateTo(td.latitude, td.longitude) }) {
                            Icon(painterResource(R.drawable.ic_navigate), contentDescription = stringResource(R.string.navigate))
                        }
                        IconButton(onClick = { onEdit(td) }) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit_trackday)) }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete_trackday)) }
                    }
                }
                item {
                    GroupPicker(td, enabled = !saving, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) { vm.selectGroup(td.id, it) }
                    if (saving) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
                if (forecastState !is ForecastState.Loaded) {
                    item { WeatherStatus(forecastState, Modifier.padding(horizontal = 16.dp)) { vm.loadForecast(td) } }
                }

                val group = td.selectedGroup
                if (group == null) {
                    item {
                        Text(
                            stringResource(R.string.select_group_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        )
                    }
                } else {
                    val forecast = (forecastState as? ForecastState.Loaded)?.forecast
                    val zone = ZoneId.systemDefault()
                    val rows = TyrePlanner.plan(td, group, forecast, rule, zone)
                    val switches = tyreSwitches(rows)
                    val visible = rows.indices.filterNot { isOver(td.date, rows[it].slot, now) }
                    val nextIndex = if (td.date == now.toLocalDate()) {
                        visible.firstOrNull { rows[it].slot is Session } ?: -1
                    } else -1
                    if (visible.isEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.trackday_over),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                            )
                        }
                    }
                    items(visible) { i ->
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            switches[i]?.let { SwitchHint(it) }
                            PlanRowCard(
                                rows[i],
                                untilStart = if (i == nextIndex) Duration.between(now, td.date.atTime(rows[i].slot.start)) else null,
                                zone = zone,
                                lunchIcon = lunchIcon,
                            )
                        }
                    }
                }
            }
            if (!headerVisible) {
                // Once the photo has scrolled away, the sessions mustn't show through the status bar.
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(MaterialTheme.colorScheme.background),
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { if (!saving) confirmDelete = false },
            title = { Text(stringResource(R.string.delete_trackday_question)) },
            text = { Text(stringResource(R.string.delete_trackday_message, td.name, td.date.format(DATE_FORMAT))) },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    vm.delete(td.id) { ok ->
                        confirmDelete = false
                        if (ok) onBack()
                    }
                }) {
                    if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.delete))
                }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private const val FORECAST_REFRESH_MILLIS = 5 * 60_000L

/** The current time, updated at the start of every minute. */
@Composable
private fun currentMinute(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val now = LocalDateTime.now()
        value = now
        delay(Duration.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)).toMillis())
    }
}

private fun isOver(date: LocalDate, slot: Slot, now: LocalDateTime): Boolean =
    !date.atTime(slot.end).isAfter(now)

/** For each row index, the tyre to switch to before that session, if it differs from the previous session. */
private fun tyreSwitches(rows: List<PlanRow>): Map<Int, Tyre> {
    val result = mutableMapOf<Int, Tyre>()
    var previous: Tyre? = null
    rows.forEachIndexed { i, row ->
        val tyre = row.tyre
        if (tyre == Tyre.RAIN || tyre == Tyre.SLICK) {
            if (previous != null && previous != tyre) result[i] = tyre
            previous = tyre
        }
    }
    return result
}

/** The title bar, track name and date on top of a photo of the track. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackHeader(td: Trackday, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    val photo = remember(td.latitude, td.longitude) { trackPhoto(td.latitude, td.longitude) }
    Box(Modifier.fillMaxWidth()) {
        Image(
            painterResource(photo.drawable),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        // Darker at the top and bottom so that the icons and the text are readable on any photo.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.55f),
                        0.4f to Color.Black.copy(alpha = 0.1f),
                        1f to Color.Black.copy(alpha = 0.75f),
                    ),
                ),
        )
        Column(Modifier.statusBarsPadding()) {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
                actions = actions,
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 16.dp)) {
                Text(td.name, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(
                    td.date.format(DATE_FORMAT).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }
        }
    }
}

/** Light status bar icons while [light] is true, so that they show on the photo. */
@Composable
private fun LightStatusBarIcons(light: Boolean) {
    val view = LocalView.current
    val darkTheme = isSystemInDarkTheme()
    DisposableEffect(view, light, darkTheme) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !light && !darkTheme
        onDispose { controller?.isAppearanceLightStatusBars = !darkTheme }
    }
}

/**
 * Starts turn-by-turn navigation by car from the phone's location to the given point, in Google Maps if it is
 * installed. Other apps also claim navigation links (Uber, for one), so Google Maps is asked directly first.
 * Falls back to driving directions on Google Maps in any app that opens web links if no app handles navigation.
 */
private fun Context.navigateTo(latitude: Double, longitude: Double) {
    val navigationUri = Uri.parse("google.navigation:q=$latitude,$longitude&mode=d")
    val googleMaps = Intent(Intent.ACTION_VIEW, navigationUri).setPackage("com.google.android.apps.maps")
    val navigation = Intent(Intent.ACTION_VIEW, navigationUri)
    val directions = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude&travelmode=driving"),
    )
    for (intent in listOf(googleMaps, navigation, directions)) {
        try {
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    Toast.makeText(this, R.string.no_navigation_app, Toast.LENGTH_LONG).show()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun GroupPicker(td: Trackday, enabled: Boolean, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    Column(modifier) {
        Text(stringResource(R.string.your_group), style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            td.groups.forEach { group ->
                FilterChip(
                    selected = group == td.selectedGroup,
                    onClick = { onSelect(group) },
                    enabled = enabled,
                    label = { Text(group) },
                    leadingIcon = groupColor(group)?.let { color ->
                        {
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .background(color, CircleShape)
                                    .border(1.dp, Color.Gray, CircleShape),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun WeatherStatus(state: ForecastState?, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        when (state) {
            null, ForecastState.Loading -> {
                Text(stringResource(R.string.forecast_loading), style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            is ForecastState.Failed -> {
                Text(stringResource(R.string.forecast_failed, errorText(state.error)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
            }
            is ForecastState.Loaded -> {}
        }
    }
}

@Composable
private fun SwitchHint(tyre: Tyre) {
    val style = tyreStyle(tyre)
    Text(
        stringResource(R.string.switch_to, stringResource(style.label).lowercase()),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun PlanRowCard(row: PlanRow, untilStart: Duration?, zone: ZoneId, lunchIcon: LunchIcon) {
    val isNext = untilStart != null
    val style = tyreStyle(row.tyre)
    Card(
        modifier = Modifier.fillMaxWidth().then(
            if (isNext) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CardDefaults.shape) else Modifier,
        ),
        colors = CardDefaults.cardColors(containerColor = style.container, contentColor = style.content),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // The title is measured first so it stays on one line; the tyre details wrap if they need to.
            Column {
                val title = when (val slot = row.slot) {
                    is Session -> sessionTitle(slot.number, untilStart, Duration.between(slot.start, slot.end))
                    is LunchBreak -> stringResource(R.string.lunch)
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text("${row.slot.start.format(TIME_FORMAT)}–${row.slot.end.format(TIME_FORMAT)}", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(16.dp))
            if (row.slot is Session) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("${style.icon} ${stringResource(style.label)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                    Text(rateText(row.maxRate), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
                    if (row.waterMm != null && row.waterMm > 0.0) {
                        Text(
                            row.dryAt?.let { stringResource(R.string.wet_until, it.atZone(zone).toLocalTime().format(TIME_FORMAT)) }
                                ?: stringResource(R.string.wet_beyond_forecast),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.End,
                        )
                    }
                    if (row.weather != null) {
                        Text(
                            stringResource(R.string.weather, if (row.weather.sunny) "☀" else "☁", row.weather.celsius.roundToInt()),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.End,
                        )
                    }
                    if (row.tyre == Tyre.RAIN && row.dryingMinutes != null) {
                        Text(
                            stringResource(R.string.dries_in, durationText(row.dryingMinutes)),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
                Text(lunchIcon.emoji, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

/**
 * "Session 3", or for the next session also when it starts: "in 10 minutes" or "in 2 hours", or while it
 * runs, the time left: "5 minutes left".
 */
@Composable
private fun sessionTitle(number: Int, untilStart: Duration?, length: Duration): String {
    if (untilStart == null) return stringResource(R.string.session_number, number)
    val minutes = ceilMinutes(untilStart)
    return when {
        minutes <= 0 -> {
            val left = ceilMinutes(untilStart + length).coerceAtLeast(1)
            pluralStringResource(R.plurals.session_number_minutes_left, left, number, left)
        }
        minutes < 60 -> pluralStringResource(R.plurals.session_number_in_minutes, minutes, number, minutes)
        else -> {
            val hours = (minutes / 60.0).roundToInt()
            pluralStringResource(R.plurals.session_number_in_hours, hours, number, hours)
        }
    }
}

private fun ceilMinutes(duration: Duration): Int = -Math.floorDiv(-duration.toMillis(), 60_000L).toInt()

/** [totalMinutes] in hours and minutes: "2 hours and 10 minutes", "2 hours" or "30 minutes". */
@Composable
private fun durationText(totalMinutes: Int): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val hoursText = pluralStringResource(R.plurals.duration_hours, hours, hours)
    val minutesText = pluralStringResource(R.plurals.duration_minutes, minutes, minutes)
    return when {
        hours == 0 -> minutesText
        minutes == 0 -> hoursText
        else -> stringResource(R.string.duration_hours_minutes, hoursText, minutesText)
    }
}

@Composable
private fun rateText(rate: Double?) = when {
    rate == null -> stringResource(R.string.no_forecast_for_time)
    rate == 0.0 -> stringResource(R.string.no_rain)
    else -> stringResource(R.string.up_to_rate, rate)
}

@Composable
private fun errorText(error: Exception) = when (error) {
    is WeatherHttpException -> stringResource(R.string.forecast_http_error, error.code)
    is UnknownHostException -> stringResource(R.string.forecast_no_connection)
    is SocketTimeoutException -> stringResource(R.string.forecast_timeout)
    else -> error.message ?: error.javaClass.simpleName
}
