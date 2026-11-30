package org.stormhub.trackdayplanner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.stormhub.trackdayplanner.MainViewModel
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.data.KNOWN_TRACKS
import org.stormhub.trackdayplanner.location.LocationState
import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.schedule.ScheduleException
import org.stormhub.trackdayplanner.schedule.Scheduler
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/** Values of `place` that aren't track names. */
private const val CURRENT_LOCATION = "@current"
private const val SAVED_LOCATION = "@saved"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(vm: MainViewModel, existing: Trackday?, onSaved: (Trackday) -> Unit, onBack: () -> Unit) {
    val location by vm.location.collectAsStateWithLifecycle()
    val targetDate by vm.targetDate.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val defaultGroups = stringResource(R.string.default_groups)

    var place by rememberSaveable { mutableStateOf(if (existing != null) SAVED_LOCATION else "") }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var dateText by rememberSaveable { mutableStateOf((existing?.date ?: targetDate).toString()) }
    var groups by rememberSaveable { mutableStateOf(existing?.groups?.joinToString(", ") ?: defaultGroups) }
    var sessionLength by rememberSaveable { mutableStateOf((existing?.sessionMinutes ?: 20).toString()) }
    var pause by rememberSaveable { mutableStateOf((existing?.pauseMinutes ?: 10).toString()) }
    var sessions by rememberSaveable { mutableStateOf((existing?.sessionsPerGroup ?: 6).toString()) }
    var firstSession by rememberSaveable { mutableStateOf((existing?.firstSession ?: LocalTime.of(9, 0)).format(TIME_FORMAT)) }
    var hasLunch by rememberSaveable { mutableStateOf(existing?.hasLunch ?: true) }
    var lunchTime by rememberSaveable { mutableStateOf((existing?.lunchTime ?: LocalTime.of(13, 0)).format(TIME_FORMAT)) }
    var lunchLength by rememberSaveable { mutableStateOf((existing?.lunchMinutes ?: 60).toString()) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var placeMenu by rememberSaveable { mutableStateOf(false) }
    var datePicker by rememberSaveable { mutableStateOf(false) }

    val date = LocalDate.parse(dateText)

    fun save() {
        val coordinates: Pair<Double, Double>? = when (place) {
            SAVED_LOCATION -> existing?.let { it.latitude to it.longitude }
            CURRENT_LOCATION -> (location as? LocationState.Found)?.let { it.latitude to it.longitude }
            else -> KNOWN_TRACKS.find { it.name == place }?.let { it.latitude to it.longitude }
        }
        val groupList = groups.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val first = parseTime(firstSession)
        val lunchAt = parseTime(lunchTime)
        val problem = when {
            coordinates == null && place == CURRENT_LOCATION -> R.string.error_location_not_ready
            coordinates == null -> R.string.error_no_place
            name.isBlank() -> R.string.error_no_name
            groupList.isEmpty() -> R.string.error_no_groups
            sessionLength.toIntOrNull() == null -> R.string.error_session_length
            pause.toIntOrNull() == null -> R.string.error_pause
            sessions.toIntOrNull() == null -> R.string.error_sessions
            first == null -> R.string.error_first_session
            hasLunch && lunchAt == null -> R.string.error_lunch_time
            hasLunch && lunchLength.toIntOrNull() == null -> R.string.error_lunch_length
            else -> null
        }
        if (problem != null) {
            error = problem
            return
        }
        val trackday = Trackday(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            date = date,
            latitude = coordinates!!.first,
            longitude = coordinates.second,
            groups = groupList,
            sessionMinutes = sessionLength.toInt(),
            pauseMinutes = pause.toInt(),
            sessionsPerGroup = sessions.toInt(),
            firstSession = first!!,
            hasLunch = hasLunch,
            lunchTime = lunchAt ?: existing?.lunchTime ?: LocalTime.of(13, 0),
            lunchMinutes = lunchLength.toIntOrNull() ?: existing?.lunchMinutes ?: 60,
            selectedGroup = existing?.selectedGroup?.takeIf { it in groupList } ?: groupList.singleOrNull(),
        )
        try {
            Scheduler.fullDay(trackday)
        } catch (e: ScheduleException) {
            error = scheduleError(e.reason)
            return
        }
        vm.save(trackday) { ok -> if (ok) onSaved(trackday) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.new_trackday else R.string.edit_trackday)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.where), style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(onClick = { placeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(placeLabel(place), modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = placeMenu, onDismissRequest = { placeMenu = false }) {
                    if (existing != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.saved_location)) }, onClick = { place = SAVED_LOCATION; placeMenu = false })
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.current_location)) },
                        enabled = location is LocationState.Found,
                        onClick = { place = CURRENT_LOCATION; placeMenu = false },
                    )
                    KNOWN_TRACKS.forEach { track ->
                        DropdownMenuItem(text = { Text(track.name) }, onClick = {
                            if (name.isBlank() || KNOWN_TRACKS.any { it.name == name }) name = track.name
                            place = track.name
                            placeMenu = false
                        })
                    }
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { datePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.DateRange, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(date.format(DATE_FORMAT).replaceFirstChar { it.uppercase() }, modifier = Modifier.weight(1f))
            }

            Text(stringResource(R.string.sessions), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = groups,
                onValueChange = { groups = it },
                label = { Text(stringResource(R.string.groups_label)) },
                supportingText = { Text(stringResource(R.string.groups_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(sessionLength, { sessionLength = it }, stringResource(R.string.session_minutes), Modifier.weight(1f))
                NumberField(pause, { pause = it }, stringResource(R.string.pause_minutes), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(sessions, { sessions = it }, stringResource(R.string.sessions_per_group), Modifier.weight(1f))
                OutlinedTextField(
                    value = firstSession,
                    onValueChange = { firstSession = it },
                    label = { Text(stringResource(R.string.first_session)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.lunch_break), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Switch(checked = hasLunch, onCheckedChange = { hasLunch = it })
            }
            if (hasLunch) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = lunchTime,
                        onValueChange = { lunchTime = it },
                        label = { Text(stringResource(R.string.lunch_at)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(lunchLength, { lunchLength = it }, stringResource(R.string.lunch_minutes), Modifier.weight(1f))
                }
            }

            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(onClick = { save() }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.save_trackday))
            }
        }
    }

    if (datePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { datePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dateText = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    datePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { datePicker = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun placeLabel(place: String) = when (place) {
    "" -> stringResource(R.string.choose_track)
    CURRENT_LOCATION -> stringResource(R.string.current_location)
    SAVED_LOCATION -> stringResource(R.string.saved_location)
    else -> place
}

private fun scheduleError(reason: ScheduleException.Reason) = when (reason) {
    ScheduleException.Reason.NO_GROUPS -> R.string.error_no_groups
    ScheduleException.Reason.SESSION_TOO_SHORT -> R.string.error_session_too_short
    ScheduleException.Reason.NEGATIVE_PAUSE -> R.string.error_negative_pause
    ScheduleException.Reason.NO_SESSIONS -> R.string.error_no_sessions
    ScheduleException.Reason.LUNCH_TOO_SHORT -> R.string.error_lunch_too_short
    ScheduleException.Reason.LUNCH_PAST_MIDNIGHT -> R.string.error_lunch_past_midnight
    ScheduleException.Reason.SESSIONS_PAST_MIDNIGHT -> R.string.error_sessions_past_midnight
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/** Accepts "9", "9:00", "09.00" and "0900". */
fun parseTime(text: String): LocalTime? {
    val t = text.trim()
    val match = Regex("""^(\d{1,2})(?:[:.]?(\d{2}))?$""").matchEntire(t) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
    return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
}
