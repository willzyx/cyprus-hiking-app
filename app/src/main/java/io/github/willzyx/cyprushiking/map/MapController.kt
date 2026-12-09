package io.github.willzyx.cyprushiking.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import android.location.Location
import android.view.MotionEvent
import io.github.willzyx.cyprushiking.geo.Geo
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.tan

/** What a tap on the map hit, topmost first: a waypoint, a trail, or a drone zone. */
sealed interface MapHit {
    data class Trail(val id: String) : MapHit
    data class Waypoint(val trailId: String, val index: Int) : MapHit
    data class Zone(val id: Int) : MapHit
}

class MapController(
    context: Context,
    view: MapView,
    private val map: MapLibreMap,
    private val style: Style,
    initialCamera: CameraPosition?,
    private val onHit: (MapHit) -> Unit,
    private val onFollowDismissed: () -> Unit,
    private val onCamera: (zoom: Double, lat: Double) -> Unit,
) {
    companion object {
        val CYPRUS_CENTER = LatLng(35.05, 33.2)
        /** Cyprus with enough sea around it to fill a phone screen; the camera cannot leave this box. */
        val MAX_BOUNDS: LatLngBounds = LatLngBounds.from(37.6, 36.0, 32.6, 30.4)
        private const val TAP_RADIUS_DP = 12f
        private const val BLUE = 0xFF1976D2.toInt()
    }

    private val density = context.resources.displayMetrics.density
    private val location = map.locationComponent

    init {
        map.uiSettings.apply {
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
            isCompassEnabled = false
            isLogoEnabled = false
            isAttributionEnabled = false  // shown by the screen, as on the websites
        }
        map.setMinZoomPreference(MapStyle.MIN_ZOOM)
        map.setMaxZoomPreference(MapStyle.MAX_ZOOM)
        map.setLatLngBoundsForCameraTarget(MAX_BOUNDS)
        map.moveCamera(
            if (initialCamera != null) CameraUpdateFactory.newCameraPosition(initialCamera)
            else CameraUpdateFactory.newLatLngZoom(CYPRUS_CENTER, 8.0)
        )
        map.addOnMapClickListener { latLng -> hitTest(latLng)?.let { onHit(it); true } ?: false }
        map.addOnCameraMoveListener { reportCamera() }
        map.addOnCameraIdleListener { reportCamera() }

        val options = LocationComponentOptions.builder(context)
            .foregroundTintColor(BLUE)
            .accuracyColor(BLUE)
            .accuracyAlpha(0.12f)
            .pulseEnabled(false)
            .build()
        location.activateLocationComponent(
            LocationComponentActivationOptions.builder(context, style)
                .locationComponentOptions(options)
                .useDefaultLocationEngine(false)
                .build()
        )
        location.addOnCameraTrackingChangedListener(object : OnCameraTrackingChangedListener {
            override fun onCameraTrackingDismissed() = onFollowDismissed()
            override fun onCameraTrackingChanged(currentMode: Int) {}
        })
        // After the location component's own move listener, which ends following first.
        catchUpOnDragStart(view)
        reportCamera()
    }

    /**
     * MapLibre starts a drag on the event where the finger passes its 4 dp threshold, but moves the
     * map only from the next event on. So the map starts a frame late and then stays behind the
     * finger by all it travelled until then. This moves the map by that distance as the drag starts.
     */
    @SuppressLint("ClickableViewAccessibility")  // only watches where the finger went down
    private fun catchUpOnDragStart(view: MapView) {
        var down: PointF? = null
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> down = PointF(event.x, event.y)
                // With two fingers the drag follows the point between them, not a finger.
                MotionEvent.ACTION_POINTER_DOWN -> down = null
            }
            false
        }
        map.addOnMoveListener(object : MapLibreMap.OnMoveListener {
            override fun onMoveBegin(detector: MoveGestureDetector) {
                val from = down ?: return
                down = null
                val to = detector.focalPoint
                map.scrollBy(to.x - from.x, to.y - from.y)
            }
            override fun onMove(detector: MoveGestureDetector) {}
            override fun onMoveEnd(detector: MoveGestureDetector) {}
        })
    }

    val cameraPosition: CameraPosition get() = map.cameraPosition

    private fun reportCamera() {
        val pos = map.cameraPosition
        onCamera(pos.zoom, pos.target?.latitude ?: CYPRUS_CENTER.latitude)
    }

    // ---- Data ----------------------------------------------------------------------------

    fun setSource(id: String, json: String) {
        style.getSourceAs<GeoJsonSource>(id)?.setGeoJson(json)
    }

    fun applyLayers(base: BaseMap, showTodo: Boolean, showDone: Boolean, showZones: Boolean) {
        MapStyle.BASE_LAYERS.forEach { style.getLayer(it)?.visible(it in base.layers) }
        MapStyle.ZONE_LAYERS.forEach { style.getLayer(it)?.visible(showZones) }
        style.getLayer(MapStyle.L_BANDS_LOW_TODO)?.visible(showTodo)
        style.getLayer(MapStyle.L_BANDS_LOW_DONE)?.visible(showDone)
        val statuses = listOfNotNull("todo".takeIf { showTodo }, "done".takeIf { showDone })
        val filter = Expression.raw("""["in",["get","status"],["literal",[${statuses.joinToString(",") { "\"$it\"" }}]]]""")
        style.getLayer(MapStyle.L_CENTERLINES)?.setFilterCompat(filter)
        style.getLayer(MapStyle.L_WAYPOINTS)?.setFilterCompat(filter)
    }

    fun highlightZone(id: Int?) {
        style.getLayer(MapStyle.L_ZONES_HIGHLIGHT)?.setFilterCompat(Expression.raw("""["==",["get","id"],${id ?: -1}]"""))
    }

    private fun Layer.visible(on: Boolean) =
        setProperties(PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE))

    private fun Layer.setFilterCompat(filter: Expression) = when (this) {
        is org.maplibre.android.style.layers.LineLayer -> setFilter(filter)
        is org.maplibre.android.style.layers.CircleLayer -> setFilter(filter)
        is org.maplibre.android.style.layers.FillLayer -> setFilter(filter)
        else -> Unit
    }

    // ---- Camera --------------------------------------------------------------------------

    /** Keeps the camera centre (and the followed position) in the part of the map not under the panel. */
    fun setPadding(topPx: Int, bottomPx: Int) {
        // A camera move would end following, as a drag does; the location component has its own.
        if (tracking) location.paddingWhileTracking(doubleArrayOf(0.0, topPx.toDouble(), 0.0, bottomPx.toDouble()))
        else map.moveCamera(CameraUpdateFactory.paddingTo(0.0, topPx.toDouble(), 0.0, bottomPx.toDouble()))
    }

    private val tracking get() = location.isLocationComponentActivated && location.cameraMode != CameraMode.NONE

    /** Never zoom out further than MAX_BOUNDS can fill the view: the map would jump while dragged. */
    fun updateMinZoom(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        fun mercY(lat: Double): Double {
            val r = lat * PI / 180
            return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2
        }
        val xFrac = (MAX_BOUNDS.longitudeEast - MAX_BOUNDS.longitudeWest) / 360
        val yFrac = mercY(MAX_BOUNDS.latitudeSouth) - mercY(MAX_BOUNDS.latitudeNorth)
        val zoom = max(log2(widthPx / density / (512 * xFrac)), log2(heightPx / density / (512 * yFrac)))
        map.setMinZoomPreference(max(MapStyle.MIN_ZOOM, zoom))
    }

    /** Fits [bounds] between the status bar and the panel, then restores the usual padding. */
    fun fitBounds(bounds: LatLngBounds, topPx: Int, bottomPx: Int) {
        val pad = (20 * density).toInt()
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, pad, topPx + pad, pad, bottomPx + pad))
        if (map.cameraPosition.zoom > MapStyle.FOLLOW_ZOOM) map.moveCamera(CameraUpdateFactory.zoomTo(MapStyle.FOLLOW_ZOOM))
        setPadding(topPx, bottomPx)
    }

    /** The zoom buttons keep following on, as on the website: only dragging the map ends it. */
    fun zoomBy(delta: Double) {
        val target = (map.cameraPosition.zoom + delta).coerceIn(map.minZoomLevel, map.maxZoomLevel)
        if (tracking) location.zoomWhileTracking(target, 250)
        else map.animateCamera(CameraUpdateFactory.zoomTo(target), 250)
    }

    // ---- Location ------------------------------------------------------------------------

    @SuppressLint("MissingPermission")  // only called once a location permission is granted
    fun showLocation(fix: Location) {
        if (!location.isLocationComponentEnabled) {
            location.isLocationComponentEnabled = true
            location.renderMode = RenderMode.NORMAL
        }
        location.forceLocationUpdate(fix)
    }

    fun hideLocation() {
        if (location.isLocationComponentActivated && location.isLocationComponentEnabled) {
            stopFollowing()
            location.isLocationComponentEnabled = false
        }
    }

    /** Follows the position until the map is dragged; false when it is outside the map's box. */
    fun follow(fix: Location): Boolean {
        if (!MAX_BOUNDS.contains(LatLng(fix.latitude, fix.longitude))) {
            stopFollowing()
            return false
        }
        showLocation(fix)
        location.setCameraMode(CameraMode.TRACKING, 750, max(map.cameraPosition.zoom, MapStyle.FOLLOW_ZOOM), null, null, null)
        return true
    }

    fun stopFollowing() {
        if (tracking) location.cameraMode = CameraMode.NONE
    }

    // ---- Taps ----------------------------------------------------------------------------

    private fun hitTest(latLng: LatLng): MapHit? {
        val p = map.projection.toScreenLocation(latLng)
        val r = TAP_RADIUS_DP * density
        val box = RectF(p.x - r, p.y - r, p.x + r, p.y + r)
        map.queryRenderedFeatures(box, MapStyle.L_WAYPOINTS).firstOrNull()?.let { f ->
            return MapHit.Waypoint(f.getStringProperty("trail"), f.getNumberProperty("index").toInt())
        }
        // MapLibre ignores polygon holes here, so a tap inside a loop trail would hit its band.
        map.queryRenderedFeatures(p, MapStyle.L_BANDS_B, MapStyle.L_BANDS_A)
            .firstOrNull { it.contains(latLng) }
            ?.let { f -> return MapHit.Trail(f.getStringProperty("trail")) }
        map.queryRenderedFeatures(box, MapStyle.L_CENTERLINES, MapStyle.L_BANDS_LOW_DONE, MapStyle.L_BANDS_LOW_TODO)
            .firstOrNull()?.let { f -> return MapHit.Trail(f.getStringProperty("trail")) }
        map.queryRenderedFeatures(p, MapStyle.L_ZONES_FILL)
            .firstOrNull { it.contains(latLng) }
            ?.let { f -> return MapHit.Zone(f.getNumberProperty("id").toInt()) }
        return null
    }

    /** Even-odd test over every ring, so holes count. */
    private fun Feature.contains(latLng: LatLng): Boolean {
        val polygons: List<List<List<Point>>> = when (val g = geometry()) {
            is Polygon -> listOf(g.coordinates())
            is MultiPolygon -> g.coordinates()
            else -> return true
        }
        return polygons.any { rings ->
            rings.count { ring ->
                Geo.pointInRing(latLng.latitude, latLng.longitude, ring.map { doubleArrayOf(it.longitude(), it.latitude()) })
            } % 2 == 1
        }
    }
}
