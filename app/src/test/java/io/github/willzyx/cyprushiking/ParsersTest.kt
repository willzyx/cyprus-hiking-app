package io.github.willzyx.cyprushiking

import io.github.willzyx.cyprushiking.geo.Elevation
import io.github.willzyx.cyprushiking.geo.Geo
import io.github.willzyx.cyprushiking.model.Status
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {
    @Test
    fun everyTrailInTheIndexParses() {
        assertTrue(TestData.index.size >= 40)
        assertEquals(TestData.index.size, TestData.trails.size)
        TestData.trails.forEach { t ->
            assertTrue(t.id, t.lines.isNotEmpty() && t.lines.all { it.size >= 2 })
            assertNotNull(t.id, t.props.distanceKm)
        }
        val troodos = TestData.trail("troodos")
        assertEquals(Status.DONE, troodos.status)
        assertEquals("Tróodos", troodos.name)
        assertEquals(7.38, troodos.props.distanceKm!!, 1e-9)
        assertTrue(troodos.props.sourceUrl!!.startsWith("https://www.wikiloc.com/"))
        assertEquals(27, troodos.waypoints.size)
    }

    @Test
    fun smoothedElevationsMatchTrailsPy() {
        val ref = JSONObject(javaClass.getResource("/smoothed-troodos.json")!!.readText())
        val expected = ref.getJSONArray("smoothed")
        val actual = Elevation.smoothed(TestData.trail("troodos").lines[0])
        assertEquals(expected.length(), actual.size)
        for (i in actual.indices) assertEquals("point $i", expected.getDouble(i), actual[i], 1e-5)
    }

    @Test
    fun elevationColorsSpanThePalette() {
        assertEquals(12, Elevation.COLORS.size)
        assertEquals("#1565c0", Elevation.COLORS.first())
        assertEquals("#c62828", Elevation.COLORS.last())
    }

    @Test
    fun everyZoneParsesAndIsTranslated() {
        val parsed = TestData.zones
        assertEquals(141, parsed.zones.size)
        assertEquals(emptyList<String>(), parsed.untranslated)
        val z131 = parsed.zones.first { it.name.startsWith("131 - ") }
        assertTrue(z131.prohibited)
        assertEquals("PROHIBITED", z131.shortCategory)
        assertEquals("#ff0000", z131.fillColor)
        assertTrue(z131.description.contains("UAS flights are prohibited"))
        assertTrue(parsed.zones.all { it.ring.first().contentEquals(it.ring.last()) })
    }

    @Test
    fun nearestTrailAndZoneMatchTheMockups() {
        // Troodos, just south of zone 131 (mockup 1): 7 m from the done trail, 107 m from the zone.
        val lat = 34.9259
        val lon = 32.8658
        val nearest = TestData.trails.minBy { Geo.distanceToLines(lat, lon, it.lines) }
        assertEquals("troodos", nearest.id)
        assertEquals(7.1, Geo.distanceToLines(lat, lon, nearest.lines), 0.5)
        val z131 = TestData.zones.zones.first { it.name.startsWith("131 - ") }
        assertFalse(Geo.pointInRing(lat, lon, z131.ring))
        assertEquals(107.0, Geo.distanceToLines(lat, lon, listOf(z131.ring)), 1.0)

        // Cape Greco (mockup 2): inside restricted zone 054.
        val z054 = TestData.zones.zones.first { it.name.startsWith("054 - ") }
        assertTrue(Geo.pointInRing(34.962785, 34.067164, z054.ring))
        assertFalse(z054.prohibited)
    }
}
