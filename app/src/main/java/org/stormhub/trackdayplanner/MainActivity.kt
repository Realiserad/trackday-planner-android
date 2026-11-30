package org.stormhub.trackdayplanner

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.stormhub.trackdayplanner.data.AppLanguage
import org.stormhub.trackdayplanner.data.AppTheme
import org.stormhub.trackdayplanner.data.LanguageSettings
import org.stormhub.trackdayplanner.data.ThemeSettings
import org.stormhub.trackdayplanner.ui.EditScreen
import org.stormhub.trackdayplanner.ui.HomeScreen
import org.stormhub.trackdayplanner.ui.PlanScreen
import org.stormhub.trackdayplanner.ui.TyreTheme
import org.stormhub.trackdayplanner.ui.syncErrorText

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    /** The language and theme this activity was created with. */
    private lateinit var language: AppLanguage
    private lateinit var appTheme: AppTheme

    override fun attachBaseContext(newBase: Context) {
        language = LanguageSettings.load(newBase)
        appTheme = ThemeSettings.load(newBase)
        super.attachBaseContext(LanguageSettings.wrap(ThemeSettings.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TyreTheme {
                App(vm)
            }
        }
    }

    /** Back from [SettingsActivity] or another app: apply what was changed in the settings and load the trackdays again. */
    override fun onRestart() {
        super.onRestart()
        if (LanguageSettings.load(this) != language || ThemeSettings.load(this) != appTheme) recreate() else vm.reloadSettings()
    }
}

private const val HOME = "home"
private const val NEW = "new"

/** Routes: "home", "new", "edit:<id>", "plan:<id>". */
@Composable
fun App(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    var route by rememberSaveable { mutableStateOf(HOME) }
    val trackdays by vm.trackdays.collectAsStateWithLifecycle()
    val editError by vm.editError.collectAsStateWithLifecycle()
    val goHome = { route = HOME }

    editError?.let { error ->
        AlertDialog(
            onDismissRequest = vm::dismissEditError,
            title = { Text(stringResource(R.string.not_saved)) },
            text = { Text(stringResource(R.string.not_saved_message, syncErrorText(error))) },
            confirmButton = { TextButton(onClick = vm::dismissEditError) { Text(stringResource(R.string.ok)) } },
        )
    }

    if (route != HOME) BackHandler { route = if (route.startsWith("edit:")) "plan:" + route.removePrefix("edit:") else HOME }

    when {
        route == HOME -> HomeScreen(
            vm = vm,
            onOpen = { route = "plan:${it.id}" },
            onCreate = { route = NEW },
            onSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
        )
        route == NEW -> EditScreen(
            vm = vm,
            existing = null,
            onSaved = { route = "plan:${it.id}" },
            onBack = goHome,
        )
        route.startsWith("edit:") -> trackdays.find { it.id == route.removePrefix("edit:") }?.let { existing ->
            EditScreen(
                vm = vm,
                existing = existing,
                onSaved = { route = "plan:${it.id}" },
                onBack = { route = "plan:" + route.removePrefix("edit:") },
            )
        }
        route.startsWith("plan:") -> PlanScreen(
            vm = vm,
            trackdayId = route.removePrefix("plan:"),
            onBack = goHome,
            onEdit = { route = "edit:${it.id}" },
        )
    }
}
