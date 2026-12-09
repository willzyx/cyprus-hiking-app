package io.github.willzyx.cyprushiking

import android.app.Application
import android.util.Log
import io.github.willzyx.cyprushiking.data.USER_AGENT
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        // The OSM tile usage policy asks for an identifying User-Agent.
        HttpRequestUtil.setOkHttpClient(
            OkHttpClient.Builder()
                .addNetworkInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
                }
                .build()
        )
        // Tiles seen once stay available offline; nothing is downloaded in bulk.
        OfflineManager.getInstance(this).setMaximumAmbientCacheSize(
            AMBIENT_CACHE_BYTES,
            object : OfflineManager.FileSourceCallback {
                override fun onSuccess() = Unit
                override fun onError(message: String) = Log.w("App", "Ambient cache: $message").let { }
            },
        )
    }

    companion object {
        const val AMBIENT_CACHE_BYTES = 1024L * 1024 * 1024
    }
}
