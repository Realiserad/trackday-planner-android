package org.stormhub.trackdayplanner.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.stormhub.trackdayplanner.BuildConfig
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.data.AppLanguage
import org.stormhub.trackdayplanner.data.AppTheme
import org.stormhub.trackdayplanner.model.LunchIcon
import org.stormhub.trackdayplanner.model.WetRule
import org.stormhub.trackdayplanner.sync.PatchbinTarget

/**
 * Every change is saved straight away; an invalid rain threshold is not saved. [sessionReminders] is held by the
 * caller, as turning it on may first need the racer to allow exact alarms.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    rule: WetRule,
    language: AppLanguage,
    theme: AppTheme,
    lunchIcon: LunchIcon,
    sessionReminders: Boolean,
    syncTarget: PatchbinTarget?,
    onRuleChange: (WetRule) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (AppTheme) -> Unit,
    onLunchIconChange: (LunchIcon) -> Unit,
    onSessionRemindersChange: (Boolean) -> Unit,
    onSyncTargetChange: (PatchbinTarget?) -> Unit,
    onLicenses: () -> Unit,
    onBack: () -> Unit,
    versionName: String = BuildConfig.VERSION_NAME,
) {
    var selectedLanguage by rememberSaveable { mutableStateOf(language) }
    var selectedTheme by rememberSaveable { mutableStateOf(theme) }
    var selectedLunchIcon by rememberSaveable { mutableStateOf(lunchIcon) }
    var threshold by rememberSaveable { mutableStateOf(formatDecimal(rule.thresholdMmPerHour)) }
    val thresholdValue = parseThreshold(threshold)
    var target by rememberSaveable { mutableStateOf(syncTarget?.toString() ?: "") }
    val targetValid = target.isBlank() || PatchbinTarget.parse(target) != null
    var showAbout by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
                actions = {
                    IconButton(onClick = onLicenses) {
                        Icon(painterResource(R.drawable.ic_licenses), contentDescription = stringResource(R.string.licenses))
                    }
                    IconButton(onClick = { showAbout = true }) {
                        Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.about))
                    }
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
            SettingCard(stringResource(R.string.language)) {
                Column(Modifier.selectableGroup()) {
                    AppLanguage.entries.forEach { option ->
                        RadioRow(
                            text = languageName(option),
                            selected = option == selectedLanguage,
                            onClick = {
                                if (option != selectedLanguage) {
                                    selectedLanguage = option
                                    onLanguageChange(option)
                                }
                            },
                        )
                    }
                }
            }
            SettingCard(stringResource(R.string.theme)) {
                Column(Modifier.selectableGroup()) {
                    AppTheme.entries.forEach { option ->
                        RadioRow(
                            text = themeName(option),
                            selected = option == selectedTheme,
                            onClick = {
                                if (option != selectedTheme) {
                                    selectedTheme = option
                                    onThemeChange(option)
                                }
                            },
                        )
                    }
                }
            }
            SettingCard(stringResource(R.string.wet_track_rule)) {
                Text(
                    stringResource(R.string.wet_track_rule_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = threshold,
                    onValueChange = {
                        threshold = it
                        parseThreshold(it)?.let { value -> onRuleChange(WetRule(value)) }
                    },
                    label = { Text(stringResource(R.string.rain_threshold)) },
                    isError = thresholdValue == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingCard(stringResource(R.string.lunch_icon)) {
                Column(Modifier.selectableGroup()) {
                    LunchIcon.entries.forEach { option ->
                        RadioRow(
                            text = "${option.emoji} ${lunchIconName(option)}",
                            selected = option == selectedLunchIcon,
                            onClick = {
                                selectedLunchIcon = option
                                onLunchIconChange(option)
                            },
                        )
                    }
                }
            }
            SettingCard(stringResource(R.string.session_reminders)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = sessionReminders,
                            role = Role.Switch,
                            onValueChange = onSessionRemindersChange,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.session_reminders_explanation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    )
                    Switch(checked = sessionReminders, onCheckedChange = null)
                }
            }
            SettingCard(stringResource(R.string.sync_title)) {
                OutlinedTextField(
                    value = target,
                    onValueChange = {
                        target = it
                        if (it.isBlank()) onSyncTargetChange(null)
                        else PatchbinTarget.parse(it)?.let(onSyncTargetChange)
                    },
                    label = { Text(stringResource(R.string.sync_target)) },
                    isError = !targetValid,
                    supportingText = if (targetValid) null else {
                        { Text(stringResource(R.string.sync_target_error)) }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showAbout) {
        val uriHandler = LocalUriHandler.current
        AlertDialog(
            onDismissRequest = { showAbout = false },
            icon = { AppIcon() },
            title = { Text(stringResource(R.string.about)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.version, versionName))
                    Text(stringResource(R.string.developed_by))
                }
            },
            confirmButton = {
                // Both buttons in one row, as the dialog would otherwise put them together on the right.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { uriHandler.openUri("$REPOSITORY_URL/releases/tag/v$versionName") }) {
                        Text(stringResource(R.string.open_on_github))
                    }
                    TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.ok)) }
                }
            },
        )
    }
}

/** One setting, in a card with rounded corners so that the settings are clearly apart. */
@Composable
internal fun SettingCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 20 sp, the size of a preference title in the phone's own settings app.
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp))
            content()
        }
    }
}

private const val REPOSITORY_URL = "https://github.com/Realiserad/trackday-planner-android"

/**
 * The app's launcher icon, a circle like on the home screen. The launcher icon is an adaptive icon, which Compose
 * can't draw, so it is put together from its parts: the 108 dp foreground on the background colour, of which the
 * middle 72 dp shows.
 */
@Composable
private fun AppIcon() {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(colorResource(R.color.ic_launcher_background)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(64.dp * 108 / 72),
        )
    }
}

private fun parseThreshold(text: String): Double? = text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }

@Composable
private fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
    }
}

@Composable
private fun languageName(language: AppLanguage) = stringResource(
    when (language) {
        AppLanguage.SYSTEM -> R.string.language_system
        AppLanguage.ENGLISH -> R.string.language_english
        AppLanguage.SWEDISH -> R.string.language_swedish
    },
)

@Composable
private fun themeName(theme: AppTheme) = stringResource(
    when (theme) {
        AppTheme.DARK -> R.string.theme_dark
        AppTheme.LIGHT -> R.string.theme_light
        AppTheme.SYSTEM -> R.string.theme_system
    },
)

@Composable
private fun lunchIconName(icon: LunchIcon) = stringResource(
    when (icon) {
        LunchIcon.COFFEE -> R.string.lunch_icon_coffee
        LunchIcon.MEAT -> R.string.lunch_icon_meat
        LunchIcon.SOUP -> R.string.lunch_icon_soup
        LunchIcon.SALAD -> R.string.lunch_icon_salad
    },
)
