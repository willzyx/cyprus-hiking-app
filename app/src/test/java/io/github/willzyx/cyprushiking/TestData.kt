package io.github.willzyx.cyprushiking

import io.github.willzyx.cyprushiking.data.ParsedZones
import io.github.willzyx.cyprushiking.data.parseTrail
import io.github.willzyx.cyprushiking.data.parseTrailIndex
import io.github.willzyx.cyprushiking.data.parseTranslations
import io.github.willzyx.cyprushiking.data.parseZones
import io.github.willzyx.cyprushiking.model.Trail
import java.io.File

/** The real data from the sibling repositories, as the build bundles it. */
object TestData {
    private val trailsDir = File(System.getProperty("cyprusTrailsDir"), "trails")
    private val zonesDir = File(System.getProperty("cyprusGeozonesDir"))

    val index by lazy { parseTrailIndex(File(trailsDir, "index.json").readText()) }

    val trails: List<Trail> by lazy {
        index.map { (id, status) -> parseTrail(id, status, File(trailsDir, "$id.geojson").readText()) }
    }

    fun trail(id: String) = trails.first { it.id == id }

    val zones: ParsedZones by lazy {
        val kml = zonesDir.listFiles { f -> f.name.endsWith(".kml") }!!.single()
        parseZones(kml.readText(), parseTranslations(File(zonesDir, "zones-en.json").readText()))
    }
}
