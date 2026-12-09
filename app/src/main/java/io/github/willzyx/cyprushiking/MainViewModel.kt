package io.github.willzyx.cyprushiking

import android.app.Application
import android.content.Context
import android.location.Location
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.willzyx.cyprushiking.data.Dataset
import io.github.willzyx.cyprushiking.data.Origin
import io.github.willzyx.cyprushiking.data.Repository
import io.github.willzyx.cyprushiking.geo.Bands
import io.github.willzyx.cyprushiking.geo.BandsCache
import io.github.willzyx.cyprushiking.geo.BandsJson
import io.github.willzyx.cyprushiking.geo.Geo
import io.github.willzyx.cyprushiking.geo.GeoJson
import io.github.willzyx.cyprushiking.location.LocationAccess
import io.github.willzyx.cyprushiking.map.BaseMap
import io.github.willzyx.cyprushiking.map.MapHit
import io.github.willzyx.cyprushiking.model.Status
import io.github.willzyx.cyprushiking.model.Trail
import io.github.willzyx.cyprushiking.model.Waypoint
import io.github.willzyx.cyprushiking.model.Zone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLngBounds
import java.io.IOException

data class Settings(
    val base: BaseMap = BaseMap.OSM,
    val showTodo: Boolean = true,
    val showDone: Boolean = true,
    val showZones: Boolean = true,
)

/** GeoJSON for the map's sources; null until computed. */
data class MapData(
    val trailLines: String,
    val waypoints: String,
    val zones: String,
    val bandsA: String? = null,
    val bandsB: String? = null,
)

data class NearestTrail(val trail: Trail, val distanceM: Double)
data class NearestZone(val zone: Zone, val distanceM: Double, val inside: Boolean)

sealed interface Sheet {
    data class TrailInfo(val trail: Trail) : Sheet
    data class WaypointInfo(val trail: Trail, val waypoint: Waypoint) : Sheet
    data class ZoneInfo(val zone: Zone) : Sheet
    data object Layers : Sheet
}

sealed interface MapCommand {
    data class Follow(val location: Location) : MapCommand
    data class Fit(val bounds: LatLngBounds) : MapCommand
}

data class UiState(
    val settings: Settings = Settings(),
    val trails: List<Trail> = emptyList(),
    val zones: List<Zone> = emptyList(),
    val loading: Boolean = true,
    val loadError: String? = null,
    val failedTrails: Int = 0,
    val origin: Origin? = null,
    val dataDateMillis: Long = 0,
    /** The last download failed, so the data on screen may be old. */
    val offline: Boolean = false,
    val refreshing: Boolean = false,
    val lastUpdateMillis: Long = 0,
    val mapData: MapData? = null,
    val access: LocationAccess = LocationAccess.NONE,
    val location: Location? = null,
    val nearestTrail: NearestTrail? = null,
    val nearestZone: NearestZone? = null,
    val follow: Boolean = false,
    val sheet: Sheet? = null,
) {
    val doneCount get() = trails.count { it.status == Status.DONE }
    val doneKm get() = trails.filter { it.status == Status.DONE }.sumOf { it.props.distanceKm ?: 0.0 }
    val totalKm get() = trails.sumOf { it.props.distanceKm ?: 0.0 }
    val showOfflineNote get() = offline && origin != null && origin != Origin.NETWORK
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        UiState(settings = loadSettings(), lastUpdateMillis = prefs.getLong(KEY_LAST_UPDATE, 0))
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _commands = Channel<MapCommand>(Channel.BUFFERED)
    val commands = _commands.receiveAsFlow()

    /** The camera when the map was last torn down, e.g. on rotation. */
    var savedCamera: CameraPosition? = null
    /** The location permission is asked for once per process, at the first start. */
    var permissionAsked = false

    private var dataset: Dataset? = null
    private val bandsCache = BandsCache(app.filesDir)
    private var bands: BandsJson? = null
    private var bandsJob: Job? = null
    private var centerOnNextFix = false
    private var fitted = false

    init {
        viewModelScope.launch {
            val start = System.nanoTime()
            runCatching { repo.loadLocal() }
                .onSuccess {
                    Log.i(TAG, "Local data (${it.origin}) in ${(System.nanoTime() - start) / 1_000_000} ms")
                    applyDataset(it)
                    Log.i(TAG, "On the map in ${(System.nanoTime() - start) / 1_000_000} ms")
                }
                .onFailure { e ->
                    Log.e(TAG, "No local data", e)
                    _state.update { it.copy(loadError = e.message ?: e.toString()) }
                }
            refresh()
        }
    }

    fun refresh() {
        if (_state.value.refreshing) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val online = repo.loadOnline()
                val now = System.currentTimeMillis()
                prefs.edit().putLong(KEY_LAST_UPDATE, now).apply()
                _state.update { it.copy(offline = false, lastUpdateMillis = now) }
                if (online.fingerprint != dataset?.fingerprint) applyDataset(online)
                else _state.update { it.copy(origin = Origin.NETWORK, dataDateMillis = now) }
            } catch (e: IOException) {
                Log.i(TAG, "Offline: ${e.message}")
                _state.update { it.copy(offline = true) }
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }

    private suspend fun applyDataset(ds: Dataset) {
        dataset = ds
        val mapData = withContext(Dispatchers.Default) {
            MapData(GeoJson.trailLines(ds.trails), GeoJson.waypoints(ds.trails), GeoJson.zones(ds.zones))
        }
        _state.update {
            it.copy(
                trails = ds.trails, zones = ds.zones, loading = false, loadError = null,
                failedTrails = ds.failedTrails, origin = ds.origin, dataDateMillis = ds.dateMillis,
                mapData = mapData,
                // Re-resolve an open sheet against the new data.
                sheet = when (val s = it.sheet) {
                    is Sheet.TrailInfo -> ds.trails.find { t -> t.id == s.trail.id }?.let(Sheet::TrailInfo)
                    is Sheet.ZoneInfo, is Sheet.WaypointInfo -> null
                    else -> s
                },
            )
        }
        if (!fitted && savedCamera == null && ds.trails.isNotEmpty()) {
            fitted = true
            val b = LatLngBounds.Builder()
            ds.trails.forEach { t -> t.lines.forEach { l -> l.forEach { c -> b.include(org.maplibre.android.geometry.LatLng(c[1], c[0])) } } }
            _commands.send(MapCommand.Fit(b.build()))
        }
        bands = null
        rebuildBands(ds.trails, ds.fingerprint.toUInt().toString(16))
        updateNearest()
    }

    private fun rebuildBands(trails: List<Trail>, key: String) {
        bandsJob?.cancel()
        bandsJob = viewModelScope.launch {
            val start = System.nanoTime()
            val cached = withContext(Dispatchers.IO) { bandsCache.load(key) }
            val json = cached ?: withContext(Dispatchers.Default) { BandsJson.of(Bands.build(trails)) }
            Log.i(TAG, "Bands for ${trails.size} trails in ${(System.nanoTime() - start) / 1_000_000} ms" +
                if (cached != null) " (cached)" else "")
            bands = json
            publishBands()
            if (cached == null) withContext(Dispatchers.IO) { bandsCache.save(key, json) }
        }
    }

    private fun publishBands() {
        val json = bands ?: return
        val s = _state.value.settings
        val a = json.statusOnly.visible(s.showTodo, s.showDone)
        val b = json.withElevation.visible(s.showTodo, s.showDone)
        _state.update { st -> st.copy(mapData = st.mapData?.copy(bandsA = a, bandsB = b)) }
    }

    // ---- Settings ----------------------------------------------------------------------------

    fun setBase(base: BaseMap) = updateSettings { it.copy(base = base) }
    fun setShowTodo(on: Boolean) = updateSettings(bandsChanged = true) { it.copy(showTodo = on) }
    fun setShowDone(on: Boolean) = updateSettings(bandsChanged = true) { it.copy(showDone = on) }
    fun setShowZones(on: Boolean) = updateSettings { it.copy(showZones = on) }

    private fun updateSettings(bandsChanged: Boolean = false, change: (Settings) -> Settings) {
        val s = change(_state.value.settings)
        _state.update { it.copy(settings = s) }
        prefs.edit()
            .putString(KEY_BASE, s.base.name)
            .putBoolean(KEY_TODO, s.showTodo)
            .putBoolean(KEY_DONE, s.showDone)
            .putBoolean(KEY_ZONES, s.showZones)
            .apply()
        if (bandsChanged) publishBands()
        viewModelScope.launch { updateNearest() }
    }

    private fun loadSettings() = Settings(
        base = prefs.getString(KEY_BASE, null)?.let { name -> BaseMap.entries.find { it.name == name } } ?: BaseMap.OSM,
        showTodo = prefs.getBoolean(KEY_TODO, true),
        showDone = prefs.getBoolean(KEY_DONE, true),
        showZones = prefs.getBoolean(KEY_ZONES, true),
    )

    // ---- Location ----------------------------------------------------------------------------

    fun setAccess(access: LocationAccess) {
        _state.update { it.copy(access = access, location = if (access == LocationAccess.NONE) null else it.location) }
    }

    fun onLocation(fix: Location) {
        _state.update { it.copy(location = fix) }
        if (centerOnNextFix) {
            centerOnNextFix = false
            _commands.trySend(MapCommand.Follow(fix))
        }
        viewModelScope.launch { updateNearest() }
    }

    fun onLocateClick() {
        _state.update { it.copy(follow = true) }
        val fix = _state.value.location
        if (fix != null) _commands.trySend(MapCommand.Follow(fix)) else centerOnNextFix = true
    }

    fun onFollowDismissed() {
        centerOnNextFix = false
        _state.update { it.copy(follow = false) }
    }

    private suspend fun updateNearest() {
        val st = _state.value
        val fix = st.location ?: return _state.update { it.copy(nearestTrail = null, nearestZone = null) }
        val lat = fix.latitude
        val lon = fix.longitude
        val (trail, zone) = withContext(Dispatchers.Default) {
            val visibleTrails = st.trails.filter {
                if (it.status == Status.DONE) st.settings.showDone else st.settings.showTodo
            }
            val trail = visibleTrails.map { NearestTrail(it, Geo.distanceToLines(lat, lon, it.lines)) }.minByOrNull { it.distanceM }
            val zone = if (!st.settings.showZones) null else st.zones.map { z ->
                if (Geo.pointInRing(lat, lon, z.ring)) NearestZone(z, 0.0, true)
                else NearestZone(z, Geo.distanceToLines(lat, lon, listOf(z.ring)), false)
            }.minByOrNull { it.distanceM }
            trail to zone
        }
        _state.update { it.copy(nearestTrail = trail, nearestZone = zone) }
    }

    // ---- Sheets ------------------------------------------------------------------------------

    fun onMapHit(hit: MapHit) {
        val st = _state.value
        val sheet = when (hit) {
            is MapHit.Trail -> st.trails.find { it.id == hit.id }?.let(Sheet::TrailInfo)
            is MapHit.Waypoint -> st.trails.find { it.id == hit.trailId }?.let { t ->
                t.waypoints.getOrNull(hit.index)?.let { Sheet.WaypointInfo(t, it) }
            }
            is MapHit.Zone -> st.zones.find { it.id == hit.id }?.let(Sheet::ZoneInfo)
        }
        _state.update { it.copy(sheet = sheet) }
    }

    fun showLayers() = _state.update { it.copy(sheet = Sheet.Layers) }
    fun dismissSheet() = _state.update { it.copy(sheet = null) }

    companion object {
        private const val TAG = "MainViewModel"
        private const val KEY_BASE = "base"
        private const val KEY_TODO = "showTodo"
        private const val KEY_DONE = "showDone"
        private const val KEY_ZONES = "showZones"
        private const val KEY_LAST_UPDATE = "lastUpdate"
    }
}
