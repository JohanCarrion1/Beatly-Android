package com.beatly.app.core.di

import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.PlaybackRecovery
import com.beatly.app.core.player.SleepTimer
import com.beatly.app.core.recommendation.DataStoreTasteStore
import com.beatly.app.core.recommendation.RecommendationEngine
import com.beatly.app.core.recommendation.TasteStore
import com.beatly.app.feature.player.presentation.PlayerInfoViewModel
import com.beatly.app.feature.player.presentation.PlayerViewModel
import com.beatly.app.feature.player.presentation.TrackMenuViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val playerModule = module {
    single { com.beatly.app.core.player.AudioCache(androidContext(), get()) }
    single { com.beatly.app.core.player.TrackRegistry() }
    single<TasteStore> { DataStoreTasteStore(get()) }
    single { RecommendationEngine(get(), get(), songRadio = get<com.beatly.app.core.data.source.NewPipeSource>()) }
    single { PlaybackRecovery() }
    single { PlayerConnection(androidContext(), get(), get(), get()) }
    single { SleepTimer() }
    viewModel { PlayerViewModel(get(), get(), get(), get(), get(), get()) }
    viewModel { PlayerInfoViewModel(get(), get(), get(), get()) }
    viewModel { TrackMenuViewModel(get(), get(), get(), get()) }
}
