package com.beatly.app.feature.search.presentation

import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<CatalogPlaylist> = emptyList(),
    val heroArtist: Artist? = null,
    val heroSongs: List<Track> = emptyList(),
    val selectedSources: Set<TrackSource> = emptySet(),
    val error: String? = null,
    val page: Int = 1,
    val endReached: Boolean = false,
) {
    val visibleTracks: List<Track>
        get() = if (selectedSources.isEmpty()) {
            tracks
        } else {
            tracks.filter { it.source in selectedSources }
        }

    val availableSources: List<TrackSource>
        get() = tracks.map { it.source }.distinct()

    val showsHint: Boolean get() = query.isBlank()

    val hasCatalogResults: Boolean
        get() = artists.isNotEmpty() || albums.isNotEmpty() || playlists.isNotEmpty()

    val showsEmpty: Boolean
        get() = query.isNotBlank() && !isLoading && error == null &&
            visibleTracks.isEmpty() && !hasCatalogResults

    val showsError: Boolean
        get() = error != null && tracks.isEmpty() && !hasCatalogResults
}
