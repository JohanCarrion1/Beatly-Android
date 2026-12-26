package com.beatly.app.core.di
import org.koin.android.ext.koin.androidContext

import com.beatly.app.BuildConfig
import com.beatly.app.core.data.youtube.YoutubeLibraryApi
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.data.connectivity.AudioStreamVerifier
import com.beatly.app.core.data.connectivity.preferSmallerDownloads
import kotlinx.coroutines.flow.first
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.data.remote.api.ArchiveApi
import com.beatly.app.core.data.remote.api.AudiusApi
import com.beatly.app.core.data.remote.api.CcMixterApi
import com.beatly.app.core.data.remote.api.DeezerApi
import com.beatly.app.core.data.remote.api.InvidiousApi
import com.beatly.app.core.data.remote.api.JamendoApi
import com.beatly.app.core.data.remote.api.PipedApi
import com.beatly.app.core.data.remote.api.PixabayApi
import com.beatly.app.core.data.remote.api.UppbeatApi
import com.beatly.app.core.data.repository.DeezerCatalogRepositoryImpl
import com.beatly.app.core.data.remote.api.AppleMusicMetadataApi
import com.beatly.app.core.data.repository.MusicRepositoryImpl
import com.beatly.app.core.data.source.ArchiveSource
import com.beatly.app.core.data.source.AudiusSource
import com.beatly.app.core.data.source.BandcampSource
import com.beatly.app.core.data.source.CcMixterSource
import com.beatly.app.core.data.source.DeezerSource
import com.beatly.app.core.data.source.InvidiousSource
import com.beatly.app.core.data.source.JioSaavnSource
import com.beatly.app.core.data.source.JamendoSource
import com.beatly.app.core.data.source.NewPipeSource
import com.beatly.app.core.data.source.PipedSource
import com.beatly.app.core.data.source.PixabaySource
import com.beatly.app.core.data.source.UppbeatSource
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.source.SearchSource
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import java.io.File
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.core.qualifier.named
import org.koin.dsl.module
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

private const val PIXABAY_BASE_URL = "https://pixabay.com/"
private const val JSON_MEDIA_TYPE = "application/json"
private const val NETWORK_TIMEOUT_SECONDS = 5L
private const val CALL_TIMEOUT_SECONDS = 8L

val networkModule = module {

    single<YoutubeLibraryApi> {
        val privateClient = OkHttpClient.Builder()
            .callTimeout(15L, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        retrofit("https://www.googleapis.com/youtube/v3/", privateClient, get())
            .create(YoutubeLibraryApi::class.java)
    }

    single {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            explicitNulls = false
        }
    }

    single {
        OkHttpClient.Builder()
            .cache(Cache(File(androidContext().cacheDir, "http_cache"), 50L * 1024 * 1024))
            .connectTimeout(NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(4, 5, java.util.concurrent.TimeUnit.MINUTES))
            .followRedirects(true)
            .addInterceptor(com.beatly.app.core.data.remote.DeezerQuotaInterceptor())
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = if (BuildConfig.DEBUG) {
                        HttpLoggingInterceptor.Level.BASIC
                    } else {
                        HttpLoggingInterceptor.Level.NONE
                    }
                },
            )
            .build()
    }

    single(named("pixabayApi")) {
        retrofit(PIXABAY_BASE_URL, get(), get()).create(PixabayApi::class.java)
    }

    single(named("uppbeatApi")) {
        val baseUrl = BuildConfig.UPPBEAT_BASE_URL.ifBlank { "https://uppbeat.io/" }
        retrofit(baseUrl, get(), get()).create(UppbeatApi::class.java)
    }

    single(named("jamendoApi")) {
        retrofit(NetworkConstants.JAMENDO_BASE_URL, get(), get()).create(JamendoApi::class.java)
    }

    single(named("ccmixterApi")) {
        retrofit(NetworkConstants.CCMIXTER_BASE_URL, get(), get()).create(CcMixterApi::class.java)
    }

    single(named("invidiousApi")) {
        retrofit("${NetworkConstants.INVIDIOUS_DEFAULT_INSTANCE}/", get(), get())
            .create(InvidiousApi::class.java)
    }

    single(named("audiusApi")) {
        retrofit(NetworkConstants.AUDIUS_BASE_URL, get(), get()).create(AudiusApi::class.java)
    }

    single(named("pipedApi")) {
        retrofit(NetworkConstants.PIPED_BASE_URL, get(), get()).create(PipedApi::class.java)
    }

    single(named("deezerApi")) {
        retrofit(NetworkConstants.DEEZER_BASE_URL, get(), get()).create(DeezerApi::class.java)
    }

    single {
        retrofit("https://itunes.apple.com/", get(), get()).create(AppleMusicMetadataApi::class.java)
    }

    single<CatalogRepository> {
        DeezerCatalogRepositoryImpl(get(named("deezerApi")), get(), get<NewPipeSource>()::artistPortrait)
    }

    single(named("archiveApi")) {
        retrofit(NetworkConstants.ARCHIVE_BASE_URL, get(), get()).create(ArchiveApi::class.java)
    }

    single<SearchSource>(named("pixabaySource")) { PixabaySource(get(named("pixabayApi"))) }
    single<SearchSource>(named("uppbeatSource")) { UppbeatSource(get(named("uppbeatApi"))) }
    single<SearchSource>(named("ccmixterSource")) { CcMixterSource(get(named("ccmixterApi"))) }
    single<SearchSource>(named("deezerSource")) { DeezerSource(get(named("deezerApi"))) }
    single<SearchSource>(named("audiusSource")) { AudiusSource(get(named("audiusApi"))) }
    single<SearchSource>(named("archiveSource")) { ArchiveSource(get(named("archiveApi"))) }
    single<SearchSource>(named("bandcampSource")) {
        BandcampSource(
            get(),
            BuildConfig.BANDCAMP_BASE_URL.ifBlank { NetworkConstants.BANDCAMP_DEFAULT_BASE_URL },
        )
    }

    single<SearchSource>(named("jamendoSource")) {
        val prefs = get<UserPreferences>()
        JamendoSource(get(named("jamendoApi"))) {
            prefs.jamendoClientIdSnapshot().ifBlank { BuildConfig.JAMENDO_CLIENT_ID }
        }
    }

    single<SearchSource>(named("invidiousSource")) {
        val prefs = get<UserPreferences>()
        InvidiousSource(get(named("invidiousApi"))) {
            prefs.invidiousInstancesSnapshot().ifBlank {
                BuildConfig.INVIDIOUS_INSTANCES.ifBlank { InvidiousSource.DEFAULT_INSTANCES }
            }
        }
    }

    single<SearchSource>(named("pipedSource")) {
        PipedSource(get(named("pipedApi")))
    }

    single { NewPipeSource() }

    single { JioSaavnSource(get()) }
    single { AudioStreamVerifier(get()) }

    single {
        com.beatly.app.core.data.connectivity.AudioConnectivityChecker(
            audiusApi = get(named("audiusApi")),
            pipedApi = get(named("pipedApi")),
            newPipeSource = get<NewPipeSource>(),
            userPreferences = get(),
        )
    }

    single<MusicRepository> {
        val prefs = get<UserPreferences>()
        val appContext = androidContext()
        val contentResolver = appContext.contentResolver
        val sources = listOf<SearchSource>(
            get<NewPipeSource>(),
            get(named("audiusSource")),
            get(named("pipedSource")),
            get(named("invidiousSource")),
            get(named("deezerSource")),
            get(named("jamendoSource")),
        )
        MusicRepositoryImpl(
            verifier = get<AudioStreamVerifier>(),
            downloads = get(),
            sources = sources,
            newPipe = get<NewPipeSource>(),
            jiosaavn = get<JioSaavnSource>(),
            audius = get<SearchSource>(named("audiusSource")) as AudiusSource,
            piped = get<SearchSource>(named("pipedSource")) as PipedSource,
            invidious = get<SearchSource>(named("invidiousSource")) as InvidiousSource,
            archive = get<SearchSource>(named("archiveSource")) as ArchiveSource,
            preferLowDownloadBitrate = {
                prefs.downloadQuality.first().prefersLowBitrate(preferSmallerDownloads(appContext))
            },
            enabledSourcesProvider = { prefs.enabledSourcesSnapshot() },
            canReadLocalAudio = { path ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.beatly.app.core.domain.util.networkResult {
                        val uri = android.net.Uri.parse(path)
                        when (uri.scheme) {
                            "content" -> contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                                it.length != 0L
                            } == true
                            "file", null -> uri.path?.let { java.io.File(it).length() > 0L } == true
                            else -> false
                        }
                    } == true
                }
            },
            memory = com.beatly.app.core.data.repository.StreamMemory(
                java.io.File(androidContext().noBackupFilesDir, "stream-memory-newpipe.tsv"),
            ),
        )
    }
}

private fun retrofit(baseUrl: String, client: OkHttpClient, json: Json): Retrofit {
    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory(JSON_MEDIA_TYPE.toMediaType()))
        .build()
}
