package com.beatly.app.core.di

import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.SleepTimer
import com.beatly.app.feature.player.presentation.PlayerViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val playerModule = module {
    single { PlayerConnection(androidContext(), get(), get(), get()) }
    single { SleepTimer() }
    viewModel { PlayerViewModel(get(), get(), get(), get(), get()) }
}
