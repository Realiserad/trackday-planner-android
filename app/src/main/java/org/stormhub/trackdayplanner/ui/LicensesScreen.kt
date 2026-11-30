package org.stormhub.trackdayplanner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.data.GENERIC_TRACK_PHOTO
import org.stormhub.trackdayplanner.data.KNOWN_TRACKS

/** The licenses of the data, photos and libraries the app uses, one card each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.licenses)) },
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingCard(stringResource(R.string.licenses_weather_title)) {
                Text(stringResource(R.string.licenses_weather))
            }
            SettingCard(stringResource(R.string.licenses_tracks_title)) {
                Text(stringResource(R.string.licenses_tracks))
            }
            SettingCard(stringResource(R.string.track_photos_title)) {
                Text(stringResource(R.string.track_photos))
                val credits = KNOWN_TRACKS.mapNotNull { track -> track.photo?.let { track.name to it } } +
                    (stringResource(R.string.other_tracks_photo) to GENERIC_TRACK_PHOTO)
                Column {
                    credits.forEach { (name, photo) ->
                        if (photo.author == null || photo.license == null) return@forEach
                        CreditLine(stringResource(R.string.photo_credit, name, photo.author, photo.license))
                    }
                }
            }
            SettingCard(stringResource(R.string.licenses_libraries_title)) {
                Text(stringResource(R.string.licenses_libraries))
                Column {
                    stringArrayResource(R.array.open_source_libraries).forEach { CreditLine(it) }
                }
                Text(stringResource(R.string.licenses_libraries_other))
                Column {
                    stringArrayResource(R.array.open_source_libraries_other).forEach { CreditLine(it) }
                }
            }
        }
    }
}

@Composable
private fun CreditLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
