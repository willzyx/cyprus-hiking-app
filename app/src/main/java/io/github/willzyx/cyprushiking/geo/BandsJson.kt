package io.github.willzyx.cyprushiking.geo

import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** One band set as GeoJSON, for each combination of the Done and Not done overlays. */
class BandVariants(val todoOnly: String, val doneOnly: String, val both: String) {
    fun visible(showTodo: Boolean, showDone: Boolean): String = when {
        showTodo && showDone -> both
        showTodo -> todoOnly
        showDone -> doneOnly
        else -> GeoJson.EMPTY
    }

    internal val all get() = listOf(todoOnly, doneOnly, both)
}

/** The bands as the map draws them: [statusOnly] below the elevation zoom, [withElevation] from it. */
class BandsJson(val statusOnly: BandVariants, val withElevation: BandVariants) {
    companion object {
        fun of(result: Bands.Result) = BandsJson(variants(result.statusOnly), variants(result.withElevation))

        private fun variants(set: Bands.BandSet) =
            BandVariants(GeoJson.bands(set.todoOnly), GeoJson.bands(set.doneOnly), GeoJson.bands(set.both))
    }
}

/**
 * Bands take seconds to compute on a phone, so they are kept on disk per dataset: one gzipped
 * file, replaced when the trails change.
 */
class BandsCache(private val dir: File) {
    private fun file(key: String) = File(dir, "bands-$VERSION-$key.bin.gz")

    fun load(key: String): BandsJson? {
        val f = file(key)
        if (!f.exists()) return null
        return try {
            DataInputStream(GZIPInputStream(f.inputStream().buffered(), 1 shl 16)).use { input ->
                fun read(): String = ByteArray(input.readInt()).also { input.readFully(it) }.toString(Charsets.UTF_8)
                fun variants() = BandVariants(read(), read(), read())
                BandsJson(variants(), variants())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable band cache, recomputing", e)
            f.delete()
            null
        }
    }

    fun save(key: String, json: BandsJson) {
        dir.mkdirs()
        val f = file(key)
        val tmp = File(dir, f.name + ".tmp")
        try {
            DataOutputStream(GZIPOutputStream(tmp.outputStream().buffered(), 1 shl 16)).use { out ->
                (json.statusOnly.all + json.withElevation.all).forEach { s ->
                    val bytes = s.toByteArray(Charsets.UTF_8)
                    out.writeInt(bytes.size)
                    out.write(bytes)
                }
            }
            if (!tmp.renameTo(f)) error("rename failed")
            dir.listFiles { other -> other.name.startsWith("bands-") && other != f }?.forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "Could not save the band cache", e)
            tmp.delete()
        }
    }

    companion object {
        private const val TAG = "BandsCache"
        /** Bump when the band geometry or its GeoJSON changes. */
        private const val VERSION = 1
    }
}
