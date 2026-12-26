package com.beatly.app.core.data.youtube

import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.Query

internal interface YoutubeLibraryApi {
    @Headers("Cache-Control: no-store")
    @GET("playlists?part=snippet&mine=true&maxResults=50")
    suspend fun playlists(@Header("Authorization") bearer: String, @Query("pageToken") page: String?): YoutubePage

    @Headers("Cache-Control: no-store")
    @GET("playlistItems?part=snippet&maxResults=50")
    suspend fun tracks(
        @Header("Authorization") bearer: String,
        @Query("playlistId") playlistId: String,
        @Query("pageToken") page: String?,
    ): YoutubePage
}

@Serializable
internal data class YoutubePage(
    val nextPageToken: String? = null,
    val items: List<YoutubeItem> = emptyList(),
)

@Serializable
internal data class YoutubeItem(val id: String = "", val snippet: YoutubeSnippet? = null) {
    fun toEntry(playlist: Boolean): YoutubeLibraryEntry? {
        val metadata = snippet ?: return null
        val key = if (playlist) id.takeIf(playlistId::matches) else metadata.resourceId?.videoId?.takeIf(videoId::matches)
        return YoutubeLibraryEntry(
            id = key ?: return null,
            title = metadata.title.takeIf(String::isNotBlank) ?: return null,
            subtitle = metadata.videoOwnerChannelTitle ?: metadata.channelTitle.orEmpty(),
            artwork = artworkSizes.firstNotNullOfOrNull { size ->
                metadata.thumbnails[size]?.url?.takeIf { it.startsWith("https://") }
            },
            playlist = playlist,
        )
    }

    private companion object {
        val playlistId = Regex("[A-Za-z0-9_-]{2,120}")
        val videoId = Regex("[A-Za-z0-9_-]{11}")
        val artworkSizes = listOf("maxres", "standard", "high", "medium", "default")
    }
}

@Serializable
internal data class YoutubeSnippet(
    val title: String = "",
    val channelTitle: String? = null,
    val videoOwnerChannelTitle: String? = null,
    val resourceId: YoutubeResource? = null,
    val thumbnails: Map<String, YoutubeThumbnail> = emptyMap(),
)

@Serializable
internal data class YoutubeResource(val videoId: String? = null)

@Serializable
internal data class YoutubeThumbnail(val url: String? = null)

internal data class YoutubeLibraryEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val playlist: Boolean,
) {
    val youtubeMusicUrl: String
        get() = if (playlist) "https://music.youtube.com/playlist?list=$id" else "https://music.youtube.com/watch?v=$id"
}
