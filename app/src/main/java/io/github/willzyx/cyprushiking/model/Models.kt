package io.github.willzyx.cyprushiking.model

enum class Status { DONE, TODO }

/** A coordinate as GeoJSON orders it: longitude, latitude and, when known, elevation. */
typealias Coord = DoubleArray

data class TrailProps(
    val name: String?,
    val distanceKm: Double?,
    val ascentM: Double?,
    val descentM: Double?,
    val eleMinM: Double?,
    val eleMaxM: Double?,
    val difficulty: String?,
    val trailType: String?,
    val loop: Boolean,
    val sourceUrl: String?,
)

data class Waypoint(
    val name: String,
    val type: String?,
    val lon: Double,
    val lat: Double,
    val ele: Double?,
)

class Trail(
    val id: String,
    val status: Status,
    val props: TrailProps,
    /** One or more lines of [lon, lat, ele?] points. */
    val lines: List<List<Coord>>,
    /** Elevation per point, averaged over 50 m of track; null when the track has no elevation. */
    val elevations: List<DoubleArray>?,
    val waypoints: List<Waypoint>,
) {
    val name: String get() = props.name ?: id
}

class Zone(
    val id: Int,
    val name: String,
    /** Name of the KML folder, e.g. "PROHIBITED ZONES". */
    val category: String,
    /** HTML from the KML, translated to English where a translation exists. */
    val description: String,
    val fillColor: String,
    val fillOpacity: Double,
    val strokeColor: String,
    /** Closed outer ring of [lon, lat] points. */
    val ring: List<Coord>,
) {
    val prohibited: Boolean get() = category.uppercase().startsWith("PROHIBITED")
    val shortCategory: String get() = category.uppercase().removeSuffix(" ZONES").removeSuffix(" ZONE")
}
