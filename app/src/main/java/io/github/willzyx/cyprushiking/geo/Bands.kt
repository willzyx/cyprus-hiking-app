package io.github.willzyx.cyprushiking.geo

import io.github.willzyx.cyprushiking.model.Coord
import io.github.willzyx.cyprushiking.model.Status
import io.github.willzyx.cyprushiking.model.Trail
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.CoordinateFilter
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.LineString
import org.locationtech.jts.operation.buffer.BufferOp
import org.locationtech.jts.operation.buffer.BufferParameters
import org.locationtech.jts.operation.overlayng.OverlayNG
import org.locationtech.jts.operation.overlayng.OverlayNGRobust
import org.locationtech.jts.simplify.DouglasPeuckerSimplifier
import kotlin.math.PI
import kotlin.math.cos

/**
 * Trail bands as polygons that never overlap, so a semi-transparent fill layer shows them exactly
 * like the website's opaque bands inside a semi-transparent pane: overlaps do not darken, a done
 * band covers a todo one, and inside a band the elevation band covers the status band.
 *
 * Shapes are buffered in metres in a local projection around each trail, so they are true to scale
 * at every zoom, then flattened in the website's drawing order: todo trails first, then done ones;
 * per trail its ±50 m status band, then its ±25 m elevation levels from low to high. Each new shape
 * is cut out of every shape placed before it.
 */
object Bands {
    const val BAND_RADIUS_M = 50.0
    const val ELEVATION_RADIUS_M = 25.0
    /** Track simplification before buffering; far below what a 100 m band can show. */
    private const val SIMPLIFY_M = 2.0

    val STATUS_BAND_COLOR = mapOf(Status.DONE to "#7b1fa2", Status.TODO to "#ef6c00")
    val STATUS_LINE_COLOR = mapOf(Status.DONE to "#4a148c", Status.TODO to "#bf360c")

    class Piece(var geometry: Geometry, val color: String, val trailId: String, val status: Status)

    /** Pieces for each combination of the Done / Not done switches. */
    class BandSet(val todoOnly: List<Piece>, val doneOnly: List<Piece>, val both: List<Piece>) {
        fun visible(showTodo: Boolean, showDone: Boolean): List<Piece> = when {
            showTodo && showDone -> both
            showTodo -> todoOnly
            showDone -> doneOnly
            else -> emptyList()
        }
    }

    class Result(
        /** Status bands only: below the elevation zoom. */
        val statusOnly: BandSet,
        /** Status bands with the elevation bands inside them. */
        val withElevation: BandSet,
    )

    private val factory = GeometryFactory()
    private val bufferParams = BufferParameters(4, BufferParameters.CAP_ROUND, BufferParameters.JOIN_ROUND, 5.0)

    fun build(trails: List<Trail>): Result {
        // Per trail, in parallel: its status band, and its status band and elevation levels
        // flattened among themselves.
        class Shapes(val status: Piece, val all: List<Piece>)
        val shapes: List<Shapes> = trails.parallelStream().map { trail ->
            val proj = LocalProjection.around(trail.lines)
            val band = buffer(trail.lines, BAND_RADIUS_M, proj)
            val statusPiece = Piece(band, STATUS_BAND_COLOR.getValue(trail.status), trail.id, trail.status)
            val levels = Elevation.levels(trail).mapIndexedNotNull { k, runs ->
                if (runs.isEmpty()) null
                else Piece(buffer(runs, ELEVATION_RADIUS_M, proj), Elevation.COLORS[k], trail.id, trail.status)
            }
            // The levels cover the middle of the status band: cut their union out of it once
            // rather than each level in turn.
            val flatLevels = flatten(levels)
            val rest = if (flatLevels.isEmpty()) band else difference(band, OverlayNGRobust.union(flatLevels.map { it.geometry }))
            Shapes(statusPiece, listOf(Piece(rest, statusPiece.color, trail.id, trail.status)) + flatLevels)
        }.toList()
        val todo = shapes.filter { it.status.status == Status.TODO }
        val done = shapes.filter { it.status.status == Status.DONE }
        val doneBands = done.map { it.status.geometry }

        // Every shape of a trail lies inside its status band, so whatever a later trail draws over
        // a piece is exactly that trail's status band: cutting each trail's pieces by the status
        // bands of the trails after it equals flattening everything in drawing order.
        fun group(list: List<Shapes>, pick: (Shapes) -> List<Piece>): List<Piece> =
            list.indices.toList().parallelStream().map { i ->
                cut(pick(list[i]), list.subList(i + 1, list.size).map { it.status.geometry })
            }.toList().flatten()

        fun set(pick: (Shapes) -> List<Piece>): BandSet {
            val todoOnly = group(todo, pick)
            val doneOnly = group(done, pick)
            val todoUnderDone = todoOnly.chunked(8).parallelStream().map { cut(it, doneBands) }.toList().flatten()
            return BandSet(todoOnly, doneOnly, todoUnderDone + doneOnly)
        }
        return Result(statusOnly = set { listOf(it.status) }, withElevation = set { it.all })
    }

    /** [pieces] minus every cutter that reaches them; empty pieces are dropped. */
    private fun cut(pieces: List<Piece>, cutters: List<Geometry>): List<Piece> = pieces.mapNotNull { p ->
        var g = p.geometry
        val env = g.envelopeInternal
        for (c in cutters) {
            if (g.isEmpty) break
            if (env.intersects(c.envelopeInternal)) g = difference(g, c)
        }
        if (g.isEmpty) null else Piece(g, p.color, p.trailId, p.status)
    }

    private fun flatten(shapes: List<Piece>): List<Piece> {
        val placed = ArrayList<Piece>(shapes.size)
        for (s in shapes) {
            val env = s.geometry.envelopeInternal
            for (p in placed) {
                if (!p.geometry.isEmpty && p.geometry.envelopeInternal.intersects(env)) {
                    p.geometry = difference(p.geometry, s.geometry)
                }
            }
            placed += Piece(s.geometry, s.color, s.trailId, s.status)
        }
        return placed.filter { !it.geometry.isEmpty }
    }

    private fun difference(a: Geometry, b: Geometry): Geometry = OverlayNGRobust.overlay(a, b, OverlayNG.DIFFERENCE)

    private fun buffer(lines: List<List<Coord>>, radiusM: Double, proj: LocalProjection): Geometry {
        val strings: Array<LineString> = lines.filter { it.size >= 2 }.map { line ->
            val ls = factory.createLineString(line.map { proj.forward(it[0], it[1]) }.toTypedArray())
            DouglasPeuckerSimplifier.simplify(ls, SIMPLIFY_M) as LineString
        }.toTypedArray()
        val buffered = BufferOp.bufferOp(factory.createMultiLineString(strings), radiusM, bufferParams)
        return proj.inverse(buffered)
    }

    /** Equirectangular projection in metres around a point: exact enough for a ±50 m buffer. */
    class LocalProjection(private val lon0: Double, private val lat0: Double) {
        private val ky = Geo.EARTH_RADIUS_M * PI / 180
        private val kx = ky * cos(lat0 * PI / 180)

        fun forward(lon: Double, lat: Double) = Coordinate((lon - lon0) * kx, (lat - lat0) * ky)

        fun inverse(g: Geometry): Geometry = g.copy().also { copy ->
            copy.apply(CoordinateFilter { c ->
                c.x = lon0 + c.x / kx
                c.y = lat0 + c.y / ky
            })
            copy.geometryChanged()
        }

        companion object {
            fun around(lines: List<List<Coord>>): LocalProjection {
                val all = lines.flatten()
                return LocalProjection(
                    (all.minOf { it[0] } + all.maxOf { it[0] }) / 2,
                    (all.minOf { it[1] } + all.maxOf { it[1] }) / 2,
                )
            }
        }
    }
}
