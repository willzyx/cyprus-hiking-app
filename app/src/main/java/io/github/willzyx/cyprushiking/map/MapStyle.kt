package io.github.willzyx.cyprushiking.map

/** Base maps, as on the websites. */
enum class BaseMap(val label: String, val attribution: String, val layers: List<String>) {
    OSM("OpenStreetMap", "© OpenStreetMap contributors", listOf("base-osm")),
    TOPO("Topographic", "© OpenStreetMap contributors, SRTM | Style: © OpenTopoMap (CC-BY-SA)", listOf("base-topo")),
    SATELLITE("Satellite", "Imagery © Esri, Maxar, Earthstar Geographics", listOf("base-sat")),
    HYBRID("Hybrid", "Imagery © Esri, Maxar, Earthstar Geographics", listOf("base-sat", "base-ref-transport", "base-ref-places")),
}

/**
 * The style: raster base maps, then drone zones, trail bands, centerlines and waypoints. Zoom
 * levels are MapLibre's (512-px world), one less than Leaflet's for the same scale.
 */
object MapStyle {
    const val MIN_ZOOM = 7.0
    const val MAX_ZOOM = 18.0
    /** Below this a 100 m band is narrower than 4 dp, so bands are drawn as 4 dp lines instead. */
    const val BAND_POLYGON_MIN_ZOOM = 11.3
    const val ELEVATION_MIN_ZOOM = 13.0
    /** One above the follow zoom: waypoints only when zoomed in past the hiking view. */
    const val WAYPOINT_MIN_ZOOM = 15.0
    const val FOLLOW_ZOOM = 14.0
    const val BAND_OPACITY = 0.45

    const val SRC_ZONES = "zones"
    const val SRC_TRAIL_LINES = "trail-lines"
    const val SRC_BANDS_A = "bands-a"
    const val SRC_BANDS_B = "bands-b"
    const val SRC_WAYPOINTS = "waypoints"

    const val L_ZONES_FILL = "zones-fill"
    const val L_ZONES_LINE = "zones-line"
    const val L_ZONES_HIGHLIGHT = "zones-highlight"
    const val L_BANDS_LOW_TODO = "bands-low-todo"
    const val L_BANDS_LOW_DONE = "bands-low-done"
    const val L_BANDS_A = "bands-a"
    const val L_BANDS_B = "bands-b"
    const val L_CENTERLINES = "centerlines"
    const val L_WAYPOINTS = "waypoints"

    val ZONE_LAYERS = listOf(L_ZONES_FILL, L_ZONES_LINE, L_ZONES_HIGHLIGHT)
    val BASE_LAYERS = BaseMap.entries.flatMap { it.layers }.distinct()

    private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    private fun esri(service: String) =
        "https://server.arcgisonline.com/ArcGIS/rest/services/$service/MapServer/tile/{z}/{y}/{x}"

    private fun raster(tiles: List<String>, maxzoom: Int) =
        """{"type":"raster","tiles":[${tiles.joinToString(",") { "\"$it\"" }}],"tileSize":256,"maxzoom":$maxzoom}"""

    private fun geojson(tolerance: Double) = """{"type":"geojson","data":$EMPTY,"tolerance":$tolerance}"""

    private fun baseLayer(id: String, source: String) =
        """{"id":"$id","type":"raster","source":"$source","layout":{"visibility":"none"}}"""

    val json: String = """
    {
      "version": 8,
      "sources": {
        "osm": ${raster(listOf("https://tile.openstreetmap.org/{z}/{x}/{y}.png"), 19)},
        "topo": ${raster(listOf("a", "b", "c").map { "https://$it.tile.opentopomap.org/{z}/{x}/{y}.png" }, 17)},
        "sat": ${raster(listOf(esri("World_Imagery")), 18)},
        "ref-transport": ${raster(listOf(esri("Reference/World_Transportation")), 19)},
        "ref-places": ${raster(listOf(esri("Reference/World_Boundaries_and_Places")), 19)},
        "$SRC_ZONES": ${geojson(0.375)},
        "$SRC_TRAIL_LINES": ${geojson(0.2)},
        "$SRC_BANDS_A": ${geojson(0.0)},
        "$SRC_BANDS_B": ${geojson(0.0)},
        "$SRC_WAYPOINTS": ${geojson(0.0)}
      },
      "layers": [
        {"id":"background","type":"background","paint":{"background-color":"#dddddd"}},
        ${baseLayer("base-osm", "osm")},
        ${baseLayer("base-topo", "topo")},
        ${baseLayer("base-sat", "sat")},
        ${baseLayer("base-ref-transport", "ref-transport")},
        ${baseLayer("base-ref-places", "ref-places")},
        {"id":"$L_ZONES_FILL","type":"fill","source":"$SRC_ZONES",
         "paint":{"fill-color":["get","fill"],"fill-opacity":["get","fillOpacity"]}},
        {"id":"$L_ZONES_LINE","type":"line","source":"$SRC_ZONES",
         "paint":{"line-color":["get","stroke"],"line-width":1}},
        {"id":"$L_ZONES_HIGHLIGHT","type":"line","source":"$SRC_ZONES","filter":["==",["get","id"],-1],
         "layout":{"line-join":"round"},"paint":{"line-color":"#00e5ff","line-width":4}},
        {"id":"$L_BANDS_LOW_TODO","type":"line","source":"$SRC_TRAIL_LINES","maxzoom":$BAND_POLYGON_MIN_ZOOM,
         "filter":["==",["get","status"],"todo"],"layout":{"line-cap":"round","line-join":"round"},
         "paint":{"line-color":["get","band"],"line-width":4,"line-opacity":$BAND_OPACITY}},
        {"id":"$L_BANDS_LOW_DONE","type":"line","source":"$SRC_TRAIL_LINES","maxzoom":$BAND_POLYGON_MIN_ZOOM,
         "filter":["==",["get","status"],"done"],"layout":{"line-cap":"round","line-join":"round"},
         "paint":{"line-color":["get","band"],"line-width":4,"line-opacity":$BAND_OPACITY}},
        {"id":"$L_BANDS_A","type":"fill","source":"$SRC_BANDS_A","minzoom":$BAND_POLYGON_MIN_ZOOM,"maxzoom":$ELEVATION_MIN_ZOOM,
         "paint":{"fill-color":["get","color"],"fill-opacity":$BAND_OPACITY}},
        {"id":"$L_BANDS_B","type":"fill","source":"$SRC_BANDS_B","minzoom":$ELEVATION_MIN_ZOOM,
         "paint":{"fill-color":["get","color"],"fill-opacity":$BAND_OPACITY}},
        {"id":"$L_CENTERLINES","type":"line","source":"$SRC_TRAIL_LINES",
         "layout":{"line-cap":"round","line-join":"round","line-sort-key":["get","sort"]},
         "paint":{"line-color":["get","line"],"line-width":2,"line-opacity":0.9}},
        {"id":"$L_WAYPOINTS","type":"circle","source":"$SRC_WAYPOINTS","minzoom":$WAYPOINT_MIN_ZOOM,
         "layout":{"circle-sort-key":["get","sort"]},
         "paint":{"circle-radius":5,"circle-color":["get","color"],"circle-stroke-color":"#ffffff","circle-stroke-width":1.5}}
      ]
    }
    """.trimIndent()
}
