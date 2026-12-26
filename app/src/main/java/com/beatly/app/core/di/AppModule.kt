package com.beatly.app.core.di

import com.beatly.app.feature.auth.presentation.AuthViewModel
import com.beatly.app.feature.catalog.presentation.AlbumViewModel
import com.beatly.app.feature.catalog.presentation.ArtistViewModel
import com.beatly.app.feature.catalog.presentation.CatalogPlaylistViewModel
import com.beatly.app.feature.home.presentation.HomeViewModel
import com.beatly.app.feature.library.presentation.LibraryViewModel
import com.beatly.app.feature.library.presentation.PlaylistDetailViewModel
import com.beatly.app.feature.profile.presentation.ProfileViewModel
import com.beatly.app.feature.search.presentation.SearchViewModel
import com.beatly.app.feature.settings.presentation.SettingsViewModel
import com.beatly.app.feature.youtubemusic.YoutubeLibraryViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    viewModel { YoutubeLibraryViewModel(get(), get()) }
    viewModel { AuthViewModel(get(), get()) }
    viewModel { HomeViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { SearchViewModel(get(), get(), get(), get(), get(), get(), get()) }
    viewModel { LibraryViewModel(get(), get(), get(), get(), get(), get(), get(), androidContext()) }
    viewModel { PlaylistDetailViewModel(get(), get(), get(), androidContext()) }
    viewModel { SettingsViewModel(get(), get(), get(), get()) }
    viewModel { ProfileViewModel(get(), get(), get(), get(), get()) }
    viewModel { ArtistViewModel(get(), get(), get()) }
    viewModel { AlbumViewModel(get(), get()) }
    viewModel { CatalogPlaylistViewModel(get(), get()) }
}
