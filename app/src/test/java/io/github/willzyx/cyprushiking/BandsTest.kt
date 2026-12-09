package io.github.willzyx.cyprushiking

import io.github.willzyx.cyprushiking.geo.Bands
import io.github.willzyx.cyprushiking.geo.Elevation
import io.github.willzyx.cyprushiking.geo.GeoJson
import io.github.willzyx.cyprushiking.model.Status
import io.github.willzyx.cyprushiking.model.Trail
import io.github.willzyx.cyprushiking.model.TrailProps
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.operation.union.UnaryUnionOp
import kotlin.math.PI

class BandsTest {
    private fun straightTrail(id: String, status: Status, lat: Double, lon0: Double, lon1: Double) = Trail(
        id = id,
        status = status,
        props = TrailProps(id, null, null, null, null, null, null, null, false, null),
        lines = listOf(listOf(doubleArrayOf(lon0, lat), doubleArrayOf(lon1, lat))),
        elevations = null,
        waypoints = emptyList(),
    )

    /** Area in m² of a lon/lat geometry near [lat]. */
    private fun areaM2(g: Geometry, lat: Double): Double {
        val k = 6371008.8 * PI / 180
        return g.area * k * k * kotlin.math.cos(lat * PI / 180)
    }

    @Test
    fun bandIsA50mBufferTrueToScale() {
        // 1 km east-west at 35° N.
        val lat = 35.0
        val dLon = 1000 / (6371008.8 * PI / 180 * kotlin.math.cos(lat * PI / 180))
        val result = Bands.build(listOf(straightTrail("a", Status.TODO, lat, 33.0, 33.0 + dLon)))
        val band = result.statusOnly.both.single().geometry
        val expected = 1000 * 100 + PI * 50 * 50
        assertEquals(expected, areaM2(band, lat), expected * 0.01)
    }

    @Test
    fun doneCoversTodoWhereTheyOverlap() {
        val lat = 35.0
        val todo = straightTrail("todo", Status.TODO, lat, 33.000, 33.010)
        val done = straightTrail("done", Status.DONE, lat + 0.0003, 33.005, 33.015)  // ~33 m north, overlapping
        val set = Bands.build(listOf(todo, done)).statusOnly
        val todoPiece = set.both.single { it.status == Status.TODO }.geometry
        val donePiece = set.both.single { it.status == Status.DONE }.geometry
        assertEquals(0.0, areaM2(todoPiece.intersection(donePiece), lat), 1.0)
        // With done hidden, the todo band is whole again.
        val todoAlone = set.todoOnly.single().geometry
        assertTrue(areaM2(todoAlone, lat) > areaM2(todoPiece, lat) + 1000)
    }

    @Test
    fun realTrailsFlattenIntoDisjointPiecesCoveringEveryBand() {
        val trails = TestData.trails
        val start = System.nanoTime()
        val result = Bands.build(trails)
        val ms = (System.nanoTime() - start) / 1_000_000
        println("Bands.build for ${trails.size} trails: $ms ms")

        val lat = 35.0
        for ((name, pieces) in listOf(
            "statusOnly" to result.statusOnly.both,
            "elevation" to result.elevation.both,
        )) {
            for (i in pieces.indices) for (j in i + 1 until pieces.size) {
                val a = pieces[i].geometry
                val b = pieces[j].geometry
                if (!a.envelopeInternal.intersects(b.envelopeInternal)) continue
                val overlap = areaM2(a.intersection(b), lat)
                assertTrue("$name: ${pieces[i].trailId} / ${pieces[j].trailId} overlap $overlap m²", overlap < 1.0)
            }
            val covered = areaM2(UnaryUnionOp.union(pieces.map { it.geometry }), lat)
            val bands = areaM2(UnaryUnionOp.union(result.statusOnly.todoOnly.map { it.geometry } +
                result.statusOnly.doneOnly.map { it.geometry }), lat)
            assertEquals(name, bands, covered, bands * 1e-4)
        }
        // Every trail with elevation gets elevation-colored pieces, and only those.
        val withElevation = trails.filter { it.elevations != null }.map { it.id }.toSet()
        val (statusColored, colored) = result.elevation.both.partition { it.color in Bands.STATUS_BAND_COLOR.values }
        assertEquals(withElevation, colored.map { it.trailId }.toSet())
        val leftover = statusColored.map { it.trailId }.filter { it in withElevation }
        assertTrue("status-colored pieces of trails with elevation: $leftover", leftover.isEmpty())

        val json = GeoJson.bands(result.elevation.both)
        assertEquals("FeatureCollection", JSONObject(json).getString("type"))
        println("elevation GeoJSON: ${json.length / 1024} KiB, ${result.elevation.both.size} pieces")
    }

    @Test
    fun elevationFillsTheWholeBand() {
        // 1 km east-west at 35° N, climbing 100 m.
        val lat = 35.0
        val dLon = 1000 / (6371008.8 * PI / 180 * kotlin.math.cos(lat * PI / 180))
        val n = 11
        val trail = Trail(
            id = "climb",
            status = Status.DONE,
            props = TrailProps("climb", null, null, null, null, null, null, null, false, null),
            lines = listOf((0 until n).map { i -> doubleArrayOf(33.0 + dLon * i / (n - 1), lat, 10.0 * i) }),
            elevations = listOf(DoubleArray(n) { i -> 10.0 * i }),
            waypoints = emptyList(),
        )
        val result = Bands.build(listOf(trail))
        val pieces = result.elevation.both
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.color in Elevation.COLORS })

        val covered = UnaryUnionOp.union(pieces.map { it.geometry })
        val expected = 1000 * 100 + PI * 50 * 50
        assertEquals(expected, areaM2(covered, lat), expected * 0.01)
        val band = result.statusOnly.both.single().geometry
        assertEquals(0.0, areaM2(band.symDifference(covered), lat), 1.0)
    }
}
