package io.github.willzyx.cyprushiking.data

import io.github.willzyx.cyprushiking.geo.Elevation
import io.github.willzyx.cyprushiking.model.Coord
import io.github.willzyx.cyprushiking.model.Status
import io.github.willzyx.cyprushiking.model.Trail
import io.github.willzyx.cyprushiking.model.TrailProps
import io.github.willzyx.cyprushiking.model.Waypoint
import io.github.willzyx.cyprushiking.model.Zone
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/** trails/index.json: `{"<id>": {"status": "done" | "todo"}, …}`. Ids sorted, as trails.py writes them. */
fun parseTrailIndex(json: String): List<Pair<String, Status>> {
    val obj = JSONObject(json)
    return obj.keys().asSequence().sorted().map { id ->
        val status = obj.optJSONObject(id)?.optString("status")
        id to if (status == "done") Status.DONE else Status.TODO
    }.toList()
}

/** One trails/<id>.geojson: a `track` feature and any number of `waypoint` features. */
fun parseTrail(id: String, status: Status, geojson: String): Trail {
    val features = JSONObject(geojson).optJSONArray("features") ?: JSONArray()
    var track: JSONObject? = null
    val waypoints = mutableListOf<Waypoint>()
    for (i in 0 until features.length()) {
        val f = features.getJSONObject(i)
        val props = f.optJSONObject("properties") ?: continue
        val geometry = f.optJSONObject("geometry") ?: continue
        when (props.optString("kind")) {
            "track" -> if (track == null) track = f
            "waypoint" -> if (geometry.optString("type") == "Point") {
                val c = geometry.getJSONArray("coordinates")
                waypoints += Waypoint(
                    name = props.optStringOrNull("name") ?: "Waypoint",
                    type = props.optStringOrNull("type"),
                    lon = c.getDouble(0),
                    lat = c.getDouble(1),
                    ele = if (c.length() > 2) c.optDouble(2).takeIf { it.isFinite() } else null,
                )
            }
        }
    }
    val t = track ?: error("no track in file")
    val g = t.getJSONObject("geometry")
    val coords = g.getJSONArray("coordinates")
    val lines: List<List<Coord>> = when (g.optString("type")) {
        "LineString" -> listOf(parseLine(coords))
        "MultiLineString" -> (0 until coords.length()).map { parseLine(coords.getJSONArray(it)) }
        else -> error("unsupported geometry ${g.optString("type")}")
    }.filter { it.size >= 2 }
    require(lines.isNotEmpty()) { "empty track" }
    val hasElevation = lines.all { line -> line.all { it.size > 2 && it[2].isFinite() } }
    val p = t.getJSONObject("properties")
    return Trail(
        id = id,
        status = status,
        props = TrailProps(
            name = p.optStringOrNull("name"),
            distanceKm = p.optDoubleOrNull("distance_km"),
            ascentM = p.optDoubleOrNull("ascent_m"),
            descentM = p.optDoubleOrNull("descent_m"),
            eleMinM = p.optDoubleOrNull("ele_min_m"),
            eleMaxM = p.optDoubleOrNull("ele_max_m"),
            difficulty = p.optStringOrNull("difficulty"),
            trailType = p.optStringOrNull("trail_type"),
            loop = p.optBoolean("loop", false),
            sourceUrl = p.optStringOrNull("source_url")?.takeIf { WIKILOC_URL.matches(it) },
        ),
        lines = lines,
        elevations = if (hasElevation) lines.map { Elevation.smoothed(it) } else null,
        waypoints = waypoints,
    )
}

private val WIKILOC_URL = Regex("""^https://([a-z]{2,3}\.)?wikiloc\.com/[^\s"'<>]+$""")

private fun parseLine(arr: JSONArray): List<Coord> = (0 until arr.length()).map { i ->
    val c = arr.getJSONArray(i)
    if (c.length() > 2 && !c.isNull(2)) doubleArrayOf(c.getDouble(0), c.getDouble(1), c.optDouble(2))
    else doubleArrayOf(c.getDouble(0), c.getDouble(1))
}

private fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

private fun JSONObject.optDoubleOrNull(key: String): Double? =
    if (isNull(key)) null else optDouble(key).takeIf { it.isFinite() }

/** zones-en.json: a flat list of `{"original", "translation"}` pairs. */
fun parseTranslations(json: String): Map<String, String> {
    val arr = JSONArray(json)
    return (0 until arr.length()).associate { i ->
        val e = arr.getJSONObject(i)
        e.getString("original") to e.getString("translation")
    }
}

/**
 * The official geozones KML: a polygon per Placemark, its category from the parent Folder's name and
 * its colors from the Style (through a StyleMap's "normal" pair). A port of parseKML() in
 * cyprus-geozones/index.html. Strings without a translation stay as they are and are returned in
 * [untranslated].
 */
class ParsedZones(val zones: List<Zone>, val untranslated: List<String>)

fun parseZones(kml: String, translations: Map<String, String>): ParsedZones {
    val factory = DocumentBuilderFactory.newInstance()
    // The KML is a plain document: refuse DOCTYPEs, so no entity is ever expanded.
    runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    factory.isExpandEntityReferences = false
    val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(kml)))

    class Style(val fill: String?, val fillOpacity: Double?, val stroke: String?)
    fun kmlColor(text: String?): Pair<String, Double>? {
        val c = text?.trim() ?: return null
        if (c.length < 8) return null
        return "#${c.substring(6, 8)}${c.substring(4, 6)}${c.substring(2, 4)}".lowercase() to c.substring(0, 2).toInt(16) / 255.0
    }
    fun Element.first(tag: String): Element? = getElementsByTagName(tag).item(0) as Element?

    val styles = mutableMapOf<String, Style>()
    val styleEls = doc.getElementsByTagName("Style")
    for (i in 0 until styleEls.length) {
        val el = styleEls.item(i) as Element
        val id = el.getAttribute("id").takeIf { it.isNotEmpty() } ?: continue
        val poly = kmlColor(el.first("PolyStyle")?.first("color")?.textContent)
        val line = kmlColor(el.first("LineStyle")?.first("color")?.textContent)
        styles[id] = Style(poly?.first, poly?.second, line?.first)
    }
    val styleMaps = mutableMapOf<String, String>()
    val mapEls = doc.getElementsByTagName("StyleMap")
    for (i in 0 until mapEls.length) {
        val el = mapEls.item(i) as Element
        val id = el.getAttribute("id").takeIf { it.isNotEmpty() } ?: continue
        val pairs = el.getElementsByTagName("Pair")
        for (j in 0 until pairs.length) {
            val pair = pairs.item(j) as Element
            if (pair.first("key")?.textContent?.trim() == "normal") {
                pair.first("styleUrl")?.textContent?.trim()?.removePrefix("#")?.let { styleMaps[id] = it }
            }
        }
    }

    val untranslated = linkedSetOf<String>()
    fun translate(text: String): String = translations[text] ?: text.also { if (it.isNotEmpty()) untranslated += it }

    val zones = mutableListOf<Zone>()
    val folders = doc.getElementsByTagName("Folder")
    for (i in 0 until folders.length) {
        val folder = folders.item(i) as Element
        val category = folder.first("name")?.textContent?.trim() ?: "ZONE"
        val placemarks = folder.getElementsByTagName("Placemark")
        for (j in 0 until placemarks.length) {
            val pm = placemarks.item(j) as Element
            val coordsText = pm.first("coordinates")?.textContent ?: continue
            val points = coordsText.trim().split(Regex("\\s+")).mapNotNull { triplet ->
                val parts = triplet.split(',')
                val lon = parts.getOrNull(0)?.toDoubleOrNull()
                val lat = parts.getOrNull(1)?.toDoubleOrNull()
                if (lon != null && lat != null) doubleArrayOf(lon, lat) else null
            }
            if (points.size < 3) continue
            val ring = if (points.first().contentEquals(points.last())) points else points + listOf(points.first())
            val styleId = pm.first("styleUrl")?.textContent?.trim()?.removePrefix("#") ?: ""
            val style = styles[styleMaps[styleId] ?: styleId]
            val fill = style?.fill ?: "#3388ff"
            zones += Zone(
                id = zones.size,
                name = pm.first("name")?.textContent?.trim()?.let(::translate) ?: "Unnamed",
                category = category,
                description = pm.first("description")?.textContent?.trim()?.let(::translate) ?: "",
                fillColor = fill,
                fillOpacity = style?.fillOpacity ?: 0.4,
                strokeColor = style?.stroke ?: fill,
                ring = ring,
            )
        }
    }
    return ParsedZones(zones, untranslated.toList())
}
