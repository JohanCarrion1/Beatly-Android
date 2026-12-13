package com.beatly.app.core.data.download

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.player.AudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/** Resolves artwork to persistent storage so the UI and the system session can load it offline. */
internal class TrackCovers(
    private val context: Context,
    private val store: CoverStore,
    private val fetcher: CoverFetcher,
    private val downloads: DownloadRepository,
    private val audioCache: AudioCache,
) {
    fun saveEmbedded(track: Track, audio: File) {
        if (store.uriFor(track.id) != null) return
        val embedded = picture { setDataSource(audio.absolutePath) } ?: return
        val image = fetcher.normalize(embedded) ?: return
        runCatching { store.save(track.id, image) }
    }

    suspend fun saveIfMissing(track: Track, downloadedAudio: File? = null): String? = withContext(Dispatchers.IO) {
        store.uriFor(track.id)?.let { return@withContext it }

        val savedUri = track.localUri ?: downloads.observeDownload(track.id).first()?.localUri
        val embedded = downloadedAudio?.let { file ->
            picture { setDataSource(file.absolutePath) }
        } ?: savedUri?.let { uri ->
            picture { setDataSource(context, uri.toUri()) }
        }
        val localArtwork = track.artworkUrl?.toUri()?.takeIf { it.scheme in listOf("file", "content") }?.let { uri ->
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readCoverBytes() } }.getOrNull()
        }
        val image = embedded?.let(fetcher::normalize) ?: localArtwork?.let(fetcher::normalize)
            ?: fetcher.fetch(track, audioCache.resolvedArtworkUrls[track.id])
            ?: return@withContext null

        store.save(track.id, image)
        store.uriFor(track.id)
    }

    private fun picture(setSource: MediaMetadataRetriever.() -> Unit): ByteArray? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setSource()
            retriever.embeddedPicture
        } finally {
            retriever.release()
        }
    }.getOrNull()
}
