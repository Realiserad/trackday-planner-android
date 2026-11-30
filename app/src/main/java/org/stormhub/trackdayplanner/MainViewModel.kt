package org.stormhub.trackdayplanner

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.stormhub.trackdayplanner.data.SEARCH_RADIUS_KM
import org.stormhub.trackdayplanner.data.TrackdayRepository
import org.stormhub.trackdayplanner.data.distanceKm
import org.stormhub.trackdayplanner.location.LocationState
import org.stormhub.trackdayplanner.location.freshLocation
import org.stormhub.trackdayplanner.location.hasLocationPermission
import org.stormhub.trackdayplanner.location.lastKnownLocation
import org.stormhub.trackdayplanner.model.LunchIcon
import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.model.WetRule
import org.stormhub.trackdayplanner.reminder.SessionReminders
import org.stormhub.trackdayplanner.sync.Patchbin
import org.stormhub.trackdayplanner.sync.PatchbinTarget
import org.stormhub.trackdayplanner.sync.TrackdayFiles
import org.stormhub.trackdayplanner.weather.MetClient
import org.stormhub.trackdayplanner.weather.PrecipitationForecast
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

sealed interface ForecastState {
    data object Loading : ForecastState
    data class Loaded(
        val forecast: PrecipitationForecast,
        val fetchedAt: Instant,
        val latitude: Double,
        val longitude: Double,
        /** Why the last update failed, if it did; [forecast] is then older than it should be. */
        val updateError: Exception? = null,
        val updating: Boolean = false,
    ) : ForecastState
    data class Failed(val error: Exception) : ForecastState
}

data class SearchResult(val trackday: Trackday, val distanceKm: Double?)

/** Loading the trackdays from the patch request on pr.pico.sh. */
sealed interface SyncState {
    /** No patch request is set: the trackdays are only on the phone. */
    data object Off : SyncState
    data object Loading : SyncState
    data object Loaded : SyncState
    /** The trackdays shown are the ones last saved on the phone. */
    data class Failed(val error: Exception) : SyncState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = TrackdayRepository(app)
    private val met = MetClient(USER_AGENT)
    private val io = Dispatchers.IO.limitedParallelism(1)

    private val _trackdays = MutableStateFlow<List<Trackday>>(emptyList())
    val trackdays: StateFlow<List<Trackday>> = _trackdays.asStateFlow()

    private val _location = MutableStateFlow<LocationState>(LocationState.Unknown)
    val location: StateFlow<LocationState> = _location.asStateFlow()

    private val _wetRule = MutableStateFlow(WetRule())
    val wetRule: StateFlow<WetRule> = _wetRule.asStateFlow()

    private val _lunchIcon = MutableStateFlow(LunchIcon.COFFEE)
    val lunchIcon: StateFlow<LunchIcon> = _lunchIcon.asStateFlow()

    private val _forecasts = MutableStateFlow<Map<String, ForecastState>>(emptyMap())
    val forecasts: StateFlow<Map<String, ForecastState>> = _forecasts.asStateFlow()

    private val _targetDate = MutableStateFlow(computeTargetDate())
    val targetDate: StateFlow<LocalDate> = _targetDate.asStateFlow()

    private val patchbin = Patchbin()
    private var syncTarget: PatchbinTarget? = null
    private var syncJob: Job? = null

    private val _sync = MutableStateFlow<SyncState>(SyncState.Off)
    val sync: StateFlow<SyncState> = _sync.asStateFlow()

    /** A change is being saved to pr.pico.sh. */
    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    /** Why the last change couldn't be saved to pr.pico.sh, until the racer has seen it. */
    private val _editError = MutableStateFlow<Exception?>(null)
    val editError: StateFlow<Exception?> = _editError.asStateFlow()

    init {
        viewModelScope.launch {
            _trackdays.value = withContext(io) { repository.load() }
            reloadSettings()
        }
    }

    /**
     * Reads the settings again, after they have been changed in [SettingsActivity], and loads the trackdays from
     * pr.pico.sh, as they may have been changed on another phone.
     */
    fun reloadSettings() {
        viewModelScope.launch {
            val (rule, icon) = withContext(io) { repository.loadWetRule() to repository.loadLunchIcon() }
            val target = withContext(io) { repository.loadSyncTarget() }
            _wetRule.value = rule
            _lunchIcon.value = icon
            if (target != syncTarget) {
                syncJob?.cancel()
                syncTarget = target
            }
            loadFromPico()
        }
    }

    /**
     * Replaces the trackdays with those in the patch request. If the app has never pushed to it, the trackdays on
     * the phone are pushed there first, one commit each.
     */
    fun loadFromPico() {
        val target = syncTarget ?: run {
            _sync.value = SyncState.Off
            return
        }
        if (syncJob?.isActive == true) return
        _sync.value = SyncState.Loading
        syncJob = viewModelScope.launch {
            try {
                val local = _trackdays.value
                val loaded = withContext(io) {
                    patchbin.connect { connection ->
                        var history = connection.load(target)
                        if (history.commits.isEmpty() && local.isNotEmpty()) {
                            local.forEach {
                                history = TrackdayFiles.commit(history, "Add trackday ${TrackdayFiles.describe(it)}", TrackdayFiles.with(history.head, it))
                            }
                            connection.push(target, history)
                        }
                        TrackdayFiles.trackdays(history.head)
                    }
                }
                if (target != syncTarget) return@launch
                _trackdays.value = loaded
                persist()
                _sync.value = SyncState.Loaded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (target == syncTarget) _sync.value = SyncState.Failed(e)
            }
        }
    }

    fun dismissEditError() {
        _editError.value = null
    }

    fun refreshTargetDate() {
        _targetDate.value = computeTargetDate()
    }

    fun refreshLocation() {
        val app = getApplication<Application>()
        if (!hasLocationPermission(app)) {
            _location.value = LocationState.NoPermission
            return
        }
        if (locating) return
        locating = true
        val last = lastKnownLocation(app)
        _location.value = last?.let { LocationState.Found(it.latitude, it.longitude) } ?: LocationState.Loading
        viewModelScope.launch {
            val fresh = freshLocation(app)
            when {
                fresh != null -> _location.value = LocationState.Found(fresh.latitude, fresh.longitude)
                last == null -> _location.value = LocationState.Unavailable
            }
            locating = false
        }
    }

    private var locating = false

    /** Saved trackdays on [date], nearest first. Without a location, every trackday on that date matches. */
    fun search(trackdays: List<Trackday>, date: LocalDate, location: LocationState): List<SearchResult> =
        trackdays.filter { it.date == date }
            .map { td ->
                val distance = (location as? LocationState.Found)?.let {
                    distanceKm(it.latitude, it.longitude, td.latitude, td.longitude)
                }
                SearchResult(td, distance)
            }
            .filter { it.distanceKm == null || it.distanceKm <= SEARCH_RADIUS_KM }
            .sortedBy { it.distanceKm ?: 0.0 }

    fun save(trackday: Trackday, onResult: (Boolean) -> Unit = {}) = edit(onResult) { list ->
        val verb = if (list.any { it.id == trackday.id }) "Update" else "Add"
        "$verb trackday ${TrackdayFiles.describe(trackday)}" to list.filterNot { it.id == trackday.id } + trackday
    }

    fun delete(id: String, onResult: (Boolean) -> Unit = {}) = edit({ ok ->
        if (ok) {
            fetches.remove(id)?.cancel()
            _forecasts.update { it - id }
        }
        onResult(ok)
    }) { list ->
        val old = list.find { it.id == id } ?: return@edit null
        "Delete trackday ${TrackdayFiles.describe(old)}" to list.filterNot { it.id == id }
    }

    fun selectGroup(id: String, group: String) = edit({}) { list ->
        val old = list.find { it.id == id } ?: return@edit null
        "Select group $group for ${TrackdayFiles.describe(old)}" to list.map { if (it.id == id) it.copy(selectedGroup = group) else it }
    }

    /**
     * Applies [change], which returns a commit subject and the new trackdays, or null if there is nothing to change.
     * With a patch request set, the change is made to the trackdays there and pushed as one commit; if that fails,
     * nothing changes and [editError] tells why.
     */
    private fun edit(onResult: (Boolean) -> Unit, change: (List<Trackday>) -> Pair<String, List<Trackday>>?) {
        val target = syncTarget
        if (target == null) {
            change(_trackdays.value)?.let { (_, next) -> _trackdays.value = next.sortedBy { it.date } }
            persist()
            onResult(true)
            return
        }
        if (_saving.value) return
        _saving.value = true
        viewModelScope.launch {
            try {
                val next = withContext(io) {
                    patchbin.connect { connection ->
                        val history = connection.load(target)
                        val current = TrackdayFiles.trackdays(history.head)
                        val (subject, wanted) = change(current) ?: return@connect current
                        val updated = TrackdayFiles.commit(history, subject, TrackdayFiles.update(history.head, current, wanted))
                        if (updated !== history) connection.push(target, updated)
                        TrackdayFiles.trackdays(updated.head)
                    }
                }
                onResult(true)
                _trackdays.value = next
                persist()
                _sync.value = SyncState.Loaded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _editError.value = e
                onResult(false)
            } finally {
                _saving.value = false
            }
        }
    }

    private val fetches = mutableMapOf<String, Job>()

    /**
     * Fetches a new forecast for [td], replacing any fetch already running for it. A forecast already shown for
     * the same place stays on screen while the new one loads, and is kept, marked with the error, if the fetch fails.
     */
    fun loadForecast(td: Trackday) {
        fetches.remove(td.id)?.cancel()
        val shown = (_forecasts.value[td.id] as? ForecastState.Loaded)
            ?.takeIf { it.latitude == td.latitude && it.longitude == td.longitude }
        _forecasts.update { it + (td.id to (shown?.copy(updating = true) ?: ForecastState.Loading)) }
        fetches[td.id] = viewModelScope.launch {
            val state = try {
                ForecastState.Loaded(met.fetch(td.latitude, td.longitude), Instant.now(), td.latitude, td.longitude)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                shown?.copy(updateError = e, updating = false) ?: ForecastState.Failed(e)
            }
            _forecasts.update { it + (td.id to state) }
        }
    }

    private fun persist() {
        val snapshot = _trackdays.value
        viewModelScope.launch(io) {
            repository.save(snapshot)
            SessionReminders.schedule(getApplication(), snapshot)
        }
    }

    companion object {
        /** MET Norway requires an identifying User-Agent with contact details. */
        private const val USER_AGENT = "TrackdayPlanner/1.0 realiserad@gmail.com"

        /** After 5 PM the racer is planning for tomorrow. */
        fun computeTargetDate(now: LocalDateTime = LocalDateTime.now()): LocalDate =
            if (now.hour >= 17) now.toLocalDate().plusDays(1) else now.toLocalDate()
    }
}
