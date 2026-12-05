package com.beatly.app

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.util.Logger
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.data.connectivity.AudioConnectivityChecker
import com.beatly.app.core.di.APP_SCOPE
import com.beatly.app.core.di.appModule
import com.beatly.app.core.di.downloadModule
import com.beatly.app.core.di.localModule
import com.beatly.app.core.di.networkModule
import com.beatly.app.core.di.playerModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named
import org.koin.mp.KoinPlatform.getKoin
import java.util.concurrent.TimeUnit

class BeatlyApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger()
            androidContext(this@BeatlyApp)
            modules(appModule, localModule, networkModule, playerModule, downloadModule)
        }

        // Probe Audius/Piped in the background so the first play already knows what's reachable.
        runCatching {
            val koin = getKoin()
            val scope = koin.get<CoroutineScope>(named(APP_SCOPE))
            val checker = koin.get<AudioConnectivityChecker>()
            scope.launch { checker.check() }
            // Sincroniza los me gusta y las listas con la cuenta (solo si iniciaste con Google).
            koin.get<com.beatly.app.core.data.sync.LibrarySync>().start()
        }
    }

    /**
     * Coil's default OkHttp client uses its own short User-Agent and no extra headers. Several
     * cover-art CDNs (YouTube's `i.ytimg.com`, Deezer's `dzcdn.net`, Audius' R2 buckets) have been
     * seen returning 403/empty responses to that UA, which is exactly what left the UI showing the
     * coloured placeholder squares. We reuse the same browser-like UA as the rest of the app and
     * enable an on-disk cache so covers survive navigations.
     */
    override fun newImageLoader(): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", NetworkConstants.USER_AGENT)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .build()
                chain.proceed(request)
            }
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(DISK_CACHE_BYTES)
                    .build()
            }
            .crossfade(true)
            .respectCacheHeaders(false)
            .logger(
                object : Logger {
                    override var level: Int = Log.VERBOSE
                    override fun log(tag: String, priority: Int, message: String?, throwable: Throwable?) {
                        val text = when {
                            message != null && throwable != null ->
                                "$message\n${Log.getStackTraceString(throwable)}"
                            throwable != null -> Log.getStackTraceString(throwable)
                            else -> message.orEmpty()
                        }
                        Log.println(priority, tag, text)
                    }
                },
            )
            .build()
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20L
        const val DISK_CACHE_BYTES = 128L * 1024 * 1024
    }
}
