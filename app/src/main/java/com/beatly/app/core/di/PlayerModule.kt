package com.beatly.app.core.di

import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.feature.player.presentation.PlayerViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val playerModule = module {
    single { com.beatly.app.core.player.AudioCache(androidContext(), get()) }
    single { PlayerConnection(androidContext(), get()) }
    viewModel { PlayerViewModel(get(), get(), get(), get()) }
}
