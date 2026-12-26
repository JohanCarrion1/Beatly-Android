package com.beatly.app.core.navigation

object BeatlyDestinations {
    const val AUTH = "auth"
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val YOUTUBE_LIBRARY = "youtube-library"
    const val PLAYER = "player"
    const val QUEUE = "queue"
    const val SETTINGS = "settings"
    const val CREATE = "create"
    const val PLAYLIST = "playlist/{playlistId}"
    const val ARTIST = "artist/{artistId}"
    const val ALBUM = "album/{albumId}"
    const val CATALOG_PLAYLIST = "catalog-playlist/{catalogPlaylistId}"

    const val ARG_PLAYLIST_ID = "playlistId"
    const val ARG_ARTIST_ID = "artistId"
    const val ARG_ALBUM_ID = "albumId"
    const val ARG_CATALOG_PLAYLIST_ID = "catalogPlaylistId"

    fun playlist(id: Long): String = "playlist/$id"

    fun artist(id: String): String = "artist/$id"

    fun album(id: String): String = "album/$id"

    fun catalogPlaylist(id: String): String = "catalog-playlist/$id"
}
