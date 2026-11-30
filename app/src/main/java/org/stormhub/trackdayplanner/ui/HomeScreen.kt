package org.stormhub.trackdayplanner.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.stormhub.trackdayplanner.MainViewModel
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.SearchResult
import org.stormhub.trackdayplanner.SyncState
import org.stormhub.trackdayplanner.data.SEARCH_RADIUS_KM
import org.stormhub.trackdayplanner.location.LocationState
import org.stormhub.trackdayplanner.location.hasLocationPermission
import org.stormhub.trackdayplanner.model.Trackday
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, onOpen: (Trackday) -> Unit, onCreate: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val trackdays by vm.trackdays.collectAsStateWithLifecycle()
    val location by vm.location.collectAsStateWithLifecycle()
    val targetDate by vm.targetDate.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshLocation()
    }
    LaunchedEffect(Unit) {
        vm.refreshTargetDate()
        if (hasLocationPermission(context)) vm.refreshLocation()
        else permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    val found = vm.search(trackdays, targetDate, location)
    val upcoming = trackdays
        .filter { td -> td.date >= LocalDate.now() && found.none { it.trackday.id == td.id } }
        .sortedWith(compareBy({ it.date }, { it.firstSession }))

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_title)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreate,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.new_trackday)) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column {
                    Text(stringResource(R.string.current_trackday), style = MaterialTheme.typography.titleMedium)
                    if (targetDate != LocalDate.now()) {
                        Text(stringResource(R.string.showing_tomorrow), style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(locationText(location), style = MaterialTheme.typography.bodySmall)
                    if (location == LocationState.NoPermission) {
                        TextButton(onClick = { permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                            Text(stringResource(R.string.allow_location))
                        }
                    }
                    when (val state = sync) {
                        SyncState.Loading -> {
                            Text(stringResource(R.string.sync_loading), style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                        is SyncState.Failed -> {
                            Text(
                                stringResource(R.string.sync_failed, syncErrorText(state.error)),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = vm::loadFromPico) { Text(stringResource(R.string.try_again)) }
                        }
                        SyncState.Off, SyncState.Loaded -> {}
                    }
                }
                if (found.isEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.no_trackday_found), style = MaterialTheme.typography.titleMedium)
                            val date = targetDate.format(DATE_FORMAT)
                            Text(
                                if (location is LocationState.Found) stringResource(R.string.no_trackday_nearby, SEARCH_RADIUS_KM.toInt(), date)
                                else stringResource(R.string.no_trackday_on_date, date),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = onCreate) { Text(stringResource(R.string.create_trackday)) }
                        }
                    }
                } else {
                    found.forEach { TrackdayCard(it, highlighted = true, onClick = { onOpen(it.trackday) }) }
                }
            }
            if (upcoming.isNotEmpty()) {
                Text(
                    stringResource(R.string.upcoming_trackdays),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                )
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(upcoming, key = { it.id }) { td ->
                        TrackdayCard(SearchResult(td, null), highlighted = false, onClick = { onOpen(td) })
                    }
                }
            }
        }
    }
}

@Composable
private fun locationText(location: LocationState) = stringResource(
    when (location) {
        is LocationState.Found -> R.string.location_found
        LocationState.Loading, LocationState.Unknown -> R.string.location_loading
        LocationState.NoPermission -> R.string.location_no_permission
        LocationState.Unavailable -> R.string.location_unavailable
    },
)

@Composable
private fun TrackdayCard(result: SearchResult, highlighted: Boolean, onClick: () -> Unit) {
    val td = result.trackday
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (highlighted) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(td.name, style = MaterialTheme.typography.titleMedium)
            val details = listOfNotNull(
                td.date.format(DATE_FORMAT).replaceFirstChar { it.uppercase() },
                stringResource(R.string.first_session_at, td.firstSession.format(TIME_FORMAT)),
                result.distanceKm?.let { stringResource(R.string.km_away, it) },
            )
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            Text(
                td.selectedGroup?.let { stringResource(R.string.your_group_is, it) }
                    ?: stringResource(R.string.groups_are, td.groups.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
