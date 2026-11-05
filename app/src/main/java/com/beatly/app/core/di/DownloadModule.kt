package com.beatly.app.core.di

import com.beatly.app.core.data.download.DownloadManager
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

val downloadModule = module {
    single {
        DownloadManager(
            context = androidContext(),
            client = get(),
            downloadRepository = get(),
            musicRepository = get(),
            scope = get(named(APP_SCOPE)),
        )
    }
}
