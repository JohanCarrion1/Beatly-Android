package com.beatly.app.core.data.repository

import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class ArtistPortraits(
    private val channelPortrait: suspend (Artist, List<Track>) -> String?,
) {
    private data class CachedPortrait(val url: String?, val expiresAt: Long)

    private val resolved = LinkedHashMap<String, CachedPortrait>()
    private val locks = List(12) { Mutex() }
    private val requests = Semaphore(3)

    suspend fun resolve(
        artist: Artist,
        popular: suspend () -> List<Track>,
        releases: suspend () -> List<Album>,
    ): String? = locks[Math.floorMod(artist.id.hashCode(), locks.size)].withLock {
        synchronized(resolved) { resolved[artist.id] }
            ?.takeIf { it.expiresAt > System.currentTimeMillis() }
            ?.let { return@withLock it.url }

        val result = requests.withPermit {
            coroutineScope {
                val releasesTask = async { releases() }
                val songs = popular()
                distinctArtistPicture(
                    artist.pictureUrl,
                    releasesTask.await().mapNotNull(Album::coverUrl) + songs.mapNotNull(Track::artworkUrl),
                ) ?: withTimeoutOrNull(10_000) { networkResult { channelPortrait(artist, songs) } }
            }
        }
        synchronized(resolved) {
            resolved.remove(artist.id)
            resolved[artist.id] = CachedPortrait(
                result,
                System.currentTimeMillis() + if (result == null) 60_000 else 3_600_000,
            )
            if (resolved.size > 160) resolved.remove(resolved.keys.first())
        }
        result
    }

    companion object {
        /** The CDN uses the same image hash even if the path, size or extension changes. */
        fun distinctArtistPicture(picture: String?, releaseCovers: List<String>): String? {
            val url = picture?.toHttpUrlOrNull() ?: return null
            val hash = deezerAsset(url.toString(), kind = "artist") ?: return null
            val covers = releaseCovers.mapNotNull { deezerAsset(it, kind = "cover") }
            return url.toString().takeIf { covers.isNotEmpty() && hash !in covers }
        }

        private fun deezerAsset(value: String, kind: String): String? {
            val url = value.toHttpUrlOrNull() ?: return null
            if (!url.isHttps || !url.host.endsWith(".dzcdn.net")) return null
            val path = url.pathSegments
            if (path.size < 4 || path[0] != "images" || path[1] != kind) return null
            return path[2].takeIf { it.matches(Regex("[a-fA-F0-9]{32}")) }?.lowercase()
        }
    }
}
