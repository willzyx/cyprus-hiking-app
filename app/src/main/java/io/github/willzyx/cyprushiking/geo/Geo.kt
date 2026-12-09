package io.github.willzyx.cyprushiking.geo

import io.github.willzyx.cyprushiking.model.Coord
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    const val EARTH_RADIUS_M = 6371008.8
    const val EARTH_CIRCUMFERENCE_M = 40075016.686
    private const val DEG = PI / 180

    fun haversineM(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
        val p1 = lat1 * DEG
        val p2 = lat2 * DEG
        val dLat = p2 - p1
        val dLon = (lon2 - lon1) * DEG
        val h = sin(dLat / 2).let { it * it } + cos(p1) * cos(p2) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }

    /**
     * Shortest distance in metres from (lat, lon) to any of the polylines, point-to-segment, in a
     * local equirectangular projection around the point: well under 1% off at these distances.
     * A port of distanceToTrail() in cyprus-trails/index.html.
     */
    fun distanceToLines(lat: Double, lon: Double, lines: List<List<Coord>>): Double {
        val k = EARTH_RADIUS_M * DEG
        val kx = k * cos(lat * DEG)
        var best = Double.POSITIVE_INFINITY
        for (line in lines) {
            var ax = 0.0
            var ay = 0.0
            for (i in line.indices) {
                val bx = (line[i][0] - lon) * kx
                val by = (line[i][1] - lat) * k
                if (i == 0) {
                    best = min(best, sqrt(bx * bx + by * by))
                } else {
                    val dx = bx - ax
                    val dy = by - ay
                    val len2 = dx * dx + dy * dy
                    val s = if (len2 > 0) max(0.0, min(1.0, -(ax * dx + ay * dy) / len2)) else 0.0
                    val px = ax + s * dx
                    val py = ay + s * dy
                    best = min(best, sqrt(px * px + py * py))
                }
                ax = bx
                ay = by
            }
        }
        return best
    }

    /** Even-odd ray casting, like turf.booleanPointInPolygon for a polygon without holes. */
    fun pointInRing(lat: Double, lon: Double, ring: List<Coord>): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val xi = ring[i][0]
            val yi = ring[i][1]
            val xj = ring[j][0]
            val yj = ring[j][1]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Metres per density-independent pixel at a MapLibre zoom (512-px world) and latitude. */
    fun metersPerDp(zoom: Double, lat: Double): Double =
        EARTH_CIRCUMFERENCE_M * cos(lat * DEG) / (512 * Math.pow(2.0, zoom))
}
