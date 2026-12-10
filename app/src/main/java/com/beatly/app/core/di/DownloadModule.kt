package com.beatly.app.core.di

import com.beatly.app.core.data.download.CoverFetcher
import com.beatly.app.core.data.download.CoverStore
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackCovers
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.File

val downloadModule = module {
    single { CoverStore(File(androidContext().filesDir, "covers")) }
    single { CoverFetcher(get()) }
    single { TrackCovers(androidContext(), get(), get(), get(), get()) }
    single {
        DownloadManager(
            context = androidContext(),
            covers = get(),
            trackCovers = get(),
            audioCache = get(),
            downloadRepository = get(),
            scope = get(named(APP_SCOPE)),
        )
    }
}
