package io.github.willzyx.cyprushiking.geo

import io.github.willzyx.cyprushiking.model.Coord
import io.github.willzyx.cyprushiking.model.Trail
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

object Elevation {
    const val SMOOTHING_M = 50.0
    const val STEPS = 12
    val PALETTE = listOf("#1565c0", "#039be5", "#43a047", "#fdd835", "#fb8c00", "#c62828")  // low → high

    /** STEPS colors spread evenly over the palette, the first and last exactly at its ends. */
    val COLORS: List<String> = run {
        val stops = PALETTE.map { hex -> hex.drop(1).toInt(16).let { intArrayOf(it shr 16, (it shr 8) and 255, it and 255) } }
        (0 until STEPS).map { k ->
            val x = k.toDouble() / (STEPS - 1) * (stops.size - 1)
            val i = min(floor(x).toInt(), stops.size - 2)
            val f = x - i
            val rgb = (0..2).map { j -> (stops[i][j] + (stops[i + 1][j] - stops[i][j]) * f).roundToInt() }
            "#%02x%02x%02x".format(rgb[0], rgb[1], rgb[2])
        }
    }

    /**
     * Moving average of elevation over SMOOTHING_M of track centred on each point: a port of
     * smoothed_elevations() in cyprus-trails/tools/trails.py. Points must carry elevation.
     */
    fun smoothed(line: List<Coord>, windowM: Double = SMOOTHING_M): DoubleArray {
        val n = line.size
        val cum = DoubleArray(n)
        for (i in 1 until n) {
            cum[i] = cum[i - 1] + Geo.haversineM(line[i - 1][0], line[i - 1][1], line[i][0], line[i][1])
        }
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + line[i][2]
        val result = DoubleArray(n)
        var lo = 0
        var hi = 0
        for (i in 0 until n) {
            while (cum[i] - cum[lo] > windowM / 2) lo++
            while (hi + 1 < n && cum[hi + 1] - cum[i] <= windowM / 2) hi++
            result[i] = (prefix[hi + 1] - prefix[lo]) / (hi + 1 - lo)
        }
        return result
    }

    /**
     * Splits the track into runs of consecutive segments that fall into the same color level,
     * from the trail's lowest point (level 0) to its highest. Result[k] lists the runs of level k.
     * A port of elevationLevels() in cyprus-trails/index.html.
     */
    fun levels(trail: Trail): List<List<List<Coord>>> {
        val result = List(STEPS) { mutableListOf<MutableList<Coord>>() }
        val eles = trail.elevations ?: return result
        val lo = eles.minOf { it.min() }
        val hi = eles.maxOf { it.max() }
        val span = hi - lo
        trail.lines.forEachIndexed { li, line ->
            val ele = eles[li]
            var run: MutableList<Coord>? = null
            var runLevel = -1
            for (i in 1 until line.size) {
                val mid = (ele[i - 1] + ele[i]) / 2
                val k = if (span > 0) min(STEPS - 1, floor((mid - lo) / span * STEPS).toInt()) else STEPS / 2
                if (k != runLevel) {
                    run = mutableListOf(line[i - 1])
                    result[k].add(run)
                    runLevel = k
                }
                run!!.add(line[i])
            }
        }
        return result
    }
}
