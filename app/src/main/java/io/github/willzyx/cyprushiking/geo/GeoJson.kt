package io.github.willzyx.cyprushiking.geo

import io.github.willzyx.cyprushiking.model.Coord
import io.github.willzyx.cyprushiking.model.Status
import io.github.willzyx.cyprushiking.model.Trail
import io.github.willzyx.cyprushiking.model.Zone
import org.json.JSONObject
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.Polygon
import org.locationtech.jts.geom.util.PolygonExtracter

/** GeoJSON FeatureCollections for the map's sources, written as strings. */
object GeoJson {
    /** Drawing order inside a layer: done on top of todo. */
    private fun sortKey(s: Status) = if (s == Status.DONE) 1 else 0
    private fun statusName(s: Status) = if (s == Status.DONE) "done" else "todo"

    const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    fun bands(pieces: List<Bands.Piece>): String = collection(pieces.mapNotNull { p ->
        val polys = polygons(p.geometry)
        if (polys.isEmpty()) null
        else feature(multiPolygon(polys), mapOf("color" to p.color, "trail" to p.trailId, "status" to statusName(p.status)))
    })

    /** The tracks: centerlines, and the minimum-width bands when zoomed far out. */
    fun trailLines(trails: List<Trail>): String = collection(trails.map { t ->
        feature(
            """{"type":"MultiLineString","coordinates":[${t.lines.joinToString(",") { line(it) }}]}""",
            mapOf(
                "trail" to t.id,
                "status" to statusName(t.status),
                "band" to Bands.STATUS_BAND_COLOR.getValue(t.status),
                "line" to Bands.STATUS_LINE_COLOR.getValue(t.status),
                "sort" to sortKey(t.status),
            ),
        )
    })

    fun waypoints(trails: List<Trail>): String = collection(trails.flatMap { t ->
        t.waypoints.mapIndexed { i, w ->
            feature(
                """{"type":"Point","coordinates":[${num(w.lon)},${num(w.lat)}]}""",
                mapOf(
                    "trail" to t.id,
                    "index" to i,
                    "status" to statusName(t.status),
                    "color" to Bands.STATUS_LINE_COLOR.getValue(t.status),
                    "sort" to sortKey(t.status),
                ),
            )
        }
    })

    fun zones(zones: List<Zone>): String = collection(zones.map { z ->
        feature(
            """{"type":"Polygon","coordinates":[${line(z.ring)}]}""",
            mapOf("id" to z.id, "fill" to z.fillColor, "fillOpacity" to z.fillOpacity, "stroke" to z.strokeColor),
        )
    })

    private fun polygons(g: Geometry): List<Polygon> =
        @Suppress("UNCHECKED_CAST") (PolygonExtracter.getPolygons(g) as List<Polygon>).filter { !it.isEmpty }

    private fun multiPolygon(polys: List<Polygon>): String = buildString {
        append("""{"type":"MultiPolygon","coordinates":[""")
        polys.forEachIndexed { i, p ->
            if (i > 0) append(',')
            append('[')
            append(ring(p.exteriorRing.coordinates.map { doubleArrayOf(it.x, it.y) }))
            for (h in 0 until p.numInteriorRing) {
                append(',')
                append(ring(p.getInteriorRingN(h).coordinates.map { doubleArrayOf(it.x, it.y) }))
            }
            append(']')
        }
        append("]}")
    }

    private fun ring(coords: List<Coord>) = line(coords)

    private fun line(coords: List<Coord>): String =
        coords.joinToString(",", "[", "]") { "[${num(it[0])},${num(it[1])}]" }

    /** 6 decimals: about 0.1 m. */
    private fun num(v: Double): String = String.format(java.util.Locale.ROOT, "%.6f", v).trimEnd('0').trimEnd('.')

    private fun feature(geometry: String, props: Map<String, Any>): String = buildString {
        append("""{"type":"Feature","geometry":""")
        append(geometry)
        append(""","properties":{""")
        props.entries.forEachIndexed { i, (k, v) ->
            if (i > 0) append(',')
            append(JSONObject.quote(k)).append(':')
            when (v) {
                is String -> append(JSONObject.quote(v))
                is Number -> append(v.toString())
                else -> append(JSONObject.quote(v.toString()))
            }
        }
        append("}}")
    }

    private fun collection(features: List<String>): String =
        features.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")
}
