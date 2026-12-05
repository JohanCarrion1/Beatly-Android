package com.beatly.app.core.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.beatly.app.core.data.local.BeatlyDatabase
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.data.repository.DownloadRepositoryImpl
import com.beatly.app.core.data.repository.LikeRepositoryImpl
import com.beatly.app.core.data.repository.PlaylistRepositoryImpl
import com.beatly.app.core.data.session.DataStoreSessionManager
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

private const val PREFS_FILE = "beatly_prefs"

val localModule = module {
    single(named(APP_SCOPE)) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    single<DataStore<Preferences>> {
        PreferenceDataStoreFactory.create(
            produceFile = { androidContext().preferencesDataStoreFile(PREFS_FILE) },
        )
    }
    single { UserPreferences(get()) }
    single<SessionManager> { DataStoreSessionManager(get(), get(named(APP_SCOPE))) }
    single {
        com.beatly.app.core.data.auth.SupabaseAuth(
            client = get(),
            baseUrl = com.beatly.app.BuildConfig.SUPABASE_URL,
            apiKey = com.beatly.app.BuildConfig.SUPABASE_KEY,
            sessionManager = get(),
            verifiers = com.beatly.app.core.data.auth.PrefsVerifierStore(androidContext()),
            scope = get(named(APP_SCOPE)),
            tokens = com.beatly.app.core.data.sync.PrefsTokenStore(androidContext()),
        )
    }
    single {
        com.beatly.app.core.data.sync.SupabaseLibraryClient(
            client = get(),
            baseUrl = com.beatly.app.BuildConfig.SUPABASE_URL,
            apiKey = com.beatly.app.BuildConfig.SUPABASE_KEY,
            auth = get(),
        )
    }

    single {
        Room.databaseBuilder(
            androidContext(),
            BeatlyDatabase::class.java,
            "beatly.db",
        ).build()
    }
    single { get<BeatlyDatabase>().trackDao() }
    single { get<BeatlyDatabase>().likedTrackDao() }
    single { get<BeatlyDatabase>().playlistDao() }
    single { get<BeatlyDatabase>().downloadDao() }

    single {
        com.beatly.app.core.data.sync.LibrarySync(
            auth = get(),
            remote = get(),
            tracks = get(),
            likes = get(),
            playlists = get(),
            baseStore = com.beatly.app.core.data.sync.PrefsSyncBaseStore(androidContext()),
            scope = get(named(APP_SCOPE)),
        )
    }

    single<LikeRepository> { LikeRepositoryImpl(get(), get()) }
    single<PlaylistRepository> { PlaylistRepositoryImpl(get(), get()) }
    single<DownloadRepository> { DownloadRepositoryImpl(get(), get(), get()) }
}
