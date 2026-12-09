package io.github.willzyx.cyprushiking.data

import android.content.Context
import android.util.Log
import io.github.willzyx.cyprushiking.BuildConfig
import io.github.willzyx.cyprushiking.model.Trail
import io.github.willzyx.cyprushiking.model.Zone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object Urls {
    const val TRAILS = "https://willzyx.github.io/cyprus-trails/"
    const val GEOZONES = "https://willzyx.github.io/cyprus-geozones/"
    /** The KML's file name carries the dataset version; a new version needs an app update. */
    const val KML = "CYPRUS_GEO_ZONES_MAP_ver09.kml"
    const val TRANSLATIONS = "zones-en.json"
}

val USER_AGENT = "CyprusHiking/${BuildConfig.VERSION_NAME} (Android)"

/** Where a set of files came from. */
enum class Origin { NETWORK, CACHE, BUNDLED }

class Dataset(
    val trails: List<Trail>,
    val zones: List<Zone>,
    /** The least fresh origin among the files. */
    val origin: Origin,
    /** When the least fresh file was downloaded, or the bundled data's date. */
    val dateMillis: Long,
    /** Trails that failed to load or parse. */
    val failedTrails: Int,
    /** Raw texts, to tell whether a later download changed anything. */
    val fingerprint: Int,
)

/**
 * Loads trails and geozones: from GitHub Pages, else OkHttp's disk cache, else the copies bundled
 * in the APK. [loadLocal] never touches the network, so the map fills at once even in the
 * mountains; [loadOnline] then revalidates against GitHub Pages (304s are cheap).
 */
class Repository(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "data-http"), 50L * 1024 * 1024))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .build()

    private class File_(val text: String, val origin: Origin, val dateMillis: Long)

    private val bundledDate: Long by lazy {
        runCatching { context.assets.open("bundled/timestamp.txt").bufferedReader().readText().trim().toLong() }
            .getOrDefault(0L)
    }

    private fun bundled(path: String): File_ =
        File_(context.assets.open("bundled/$path").bufferedReader().readText(), Origin.BUNDLED, bundledDate)

    /** Cache only; the bundled copy when the cache has none. */
    private fun local(url: String, bundledPath: String): File_ {
        val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_CACHE).build()
        runCatching {
            client.newCall(request).execute().use { r ->
                if (r.isSuccessful) return File_(r.body!!.string(), Origin.CACHE, r.receivedResponseAtMillis)
            }
        }
        return bundled(bundledPath)
    }

    /** Network, revalidating anything cached. Throws when offline. */
    private fun online(url: String): File_ {
        val request = Request.Builder().url(url).cacheControl(CacheControl.Builder().noCache().build()).build()
        client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} for $url")
            return File_(r.body!!.string(), Origin.NETWORK, System.currentTimeMillis())
        }
    }

    suspend fun loadLocal(): Dataset = load(online = false)

    /** Throws IOException when GitHub Pages cannot be reached. */
    suspend fun loadOnline(): Dataset = load(online = true)

    private suspend fun load(online: Boolean): Dataset = withContext(Dispatchers.IO) {
        fun get(url: String, bundledPath: String) = if (online) online(url) else local(url, bundledPath)
        coroutineScope {
            val zonesJob = async {
                val kml = get(Urls.GEOZONES + Urls.KML, "geozones/${Urls.KML}")
                val tr = get(Urls.GEOZONES + Urls.TRANSLATIONS, "geozones/${Urls.TRANSLATIONS}")
                val parsed = parseZones(kml.text, parseTranslations(tr.text))
                if (parsed.untranslated.isNotEmpty()) {
                    Log.w(TAG, "No English translation in ${Urls.TRANSLATIONS} for: ${parsed.untranslated}")
                }
                parsed.zones to listOf(kml, tr)
            }
            val index = get(Urls.TRAILS + "trails/index.json", "trails/index.json")
            val trailJobs = parseTrailIndex(index.text).map { (id, status) ->
                async {
                    try {
                        val f = get(Urls.TRAILS + "trails/$id.geojson", "trails/$id.geojson")
                        parseTrail(id, status, f.text) to f
                    } catch (e: IOException) {
                        if (online) throw e  // offline: keep what is on screen
                        Log.w(TAG, "No local copy of trail $id: ${e.message}")
                        null
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "Failed to parse trail $id: ${e.message}")
                        null
                    }
                }
            }
            val loaded = trailJobs.awaitAll()
            val (zones, zoneFiles) = zonesJob.await()
            val files = listOf(index) + zoneFiles + loaded.mapNotNull { it?.second }
            val worst = files.maxOf { it.origin }
            Dataset(
                trails = loaded.mapNotNull { it?.first },
                zones = zones,
                origin = worst,
                dateMillis = files.filter { it.origin == worst }.minOf { it.dateMillis },
                failedTrails = loaded.count { it == null },
                fingerprint = files.fold(0) { acc, f -> acc * 31 + f.text.hashCode() },
            )
        }
    }

    companion object {
        private const val TAG = "Repository"
    }
}
