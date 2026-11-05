package com.beatly.app.core.data.download

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.domain.repository.MusicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val downloadRepository: DownloadRepository,
    private val musicRepository: MusicRepository,
    private val scope: CoroutineScope,
) {
    private val active = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    private val completedIds = MutableStateFlow<Set<String>>(emptySet())
    private val jobs = ConcurrentHashMap<String, Job>()

    val states: StateFlow<Map<String, TrackDownloadUi>> =
        combine(completedIds, active) { done, inProgress -> buildStates(done, inProgress) }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    init {
        scope.launch {
            downloadRepository.observeDownloads()
                .map { tracks -> tracks.map { it.id }.toSet() }
                .collect { ids -> completedIds.value = ids }
        }
    }

    fun download(track: Track, type: DownloadType = DownloadType.INTERNAL) {
        if (jobs[track.id]?.isActive == true) return

        active.update { it + (track.id to DownloadProgress(track.id, DownloadState.QUEUED)) }

        jobs[track.id] = scope.launch {
            try {
                val playable = resolvePlayable(track)
                val url = playable.audioUrl.takeIf { it.isNotBlank() }
                    ?: error("No se encontró audio para descargar")

                when (type) {
                    DownloadType.INTERNAL -> downloadInternal(playable, url)
                    DownloadType.LOCAL -> downloadLocal(playable, url)
                }
                active.update { it - track.id }
            } catch (cancelled: CancellationException) {
                active.update { it - track.id }
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Fallo al descargar ${track.id}", error)
                active.update {
                    it + (
                        track.id to DownloadProgress(
                            trackId = track.id,
                            state = DownloadState.FAILED,
                            error = error.message ?: "No se pudo descargar",
                        )
                        )
                }
            } finally {
                jobs.remove(track.id)
            }
        }
    }

    fun cancel(trackId: String) {
        jobs[trackId]?.cancel()
        active.update { it - trackId }
    }

    fun remove(trackId: String) {
        scope.launch {
            val download = downloadRepository.observeDownload(trackId).first()
            download?.filePath?.let { path -> runCatching { File(path).delete() } }
            downloadRepository.removeDownload(trackId)
            active.update { it - trackId }
        }
    }

    fun clearAll() {
        scope.launch {
            downloadRepository.observeDownloads().first().forEach { track ->
                val download = downloadRepository.observeDownload(track.id).first()
                download?.filePath?.let { path -> runCatching { File(path).delete() } }
                downloadRepository.removeDownload(track.id)
            }
            active.value = emptyMap()
        }
    }

    private suspend fun resolvePlayable(track: Track): Track {
        if (track.audioUrl.isNotBlank() && !track.previewOnly) return track
        return runCatching { musicRepository.resolvePlayable(track) }.getOrDefault(track)
    }

    /** Downloads into the app-private folder, playable offline only from inside Beatly. */
    private suspend fun downloadInternal(track: Track, url: String) {
        val destination = internalFile(track, url)
        writeToFile(url, destination) { fraction ->
            active.update {
                it + (track.id to DownloadProgress(track.id, DownloadState.DOWNLOADING, fraction))
            }
        }
        downloadRepository.saveDownload(
            track = track,
            type = DownloadType.INTERNAL,
            filePath = destination.absolutePath,
            localUri = Uri.fromFile(destination).toString(),
        )
        Log.d(TAG, "Descarga interna lista: ${destination.absolutePath}")
    }

    /**
     * Hands the file to the system [android.app.DownloadManager] so it lands in the phone's public
     * "Descargas" folder. We keep a DB row (localUri null so online playback falls back to the
     * resolved stream) purely so the UI can reflect the downloaded state.
     */
    private suspend fun downloadLocal(track: Track, url: String) {
        val fileName = "${safeName(track)}.${extension(url)}"
        val relativePath = "$LOCAL_DIR/$fileName"

        val request = android.app.DownloadManager.Request(Uri.parse(url))
            .setTitle(track.title.ifBlank { track.artist })
            .setDescription(track.artist)
            .setMimeType("audio/mpeg")
            .setNotificationVisibility(
                android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
            )
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, relativePath)

        val systemDownloadManager =
            context.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        val id = systemDownloadManager.enqueue(request)

        val publicFile = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            relativePath,
        )
        downloadRepository.saveDownload(
            track = track,
            type = DownloadType.LOCAL,
            filePath = publicFile.absolutePath,
            localUri = null,
        )
        Log.d(TAG, "Descarga pública encolada (id=$id): ${publicFile.absolutePath}")
    }

    private fun buildStates(
        done: Set<String>,
        inProgress: Map<String, DownloadProgress>,
    ): Map<String, TrackDownloadUi> {
        val result = HashMap<String, TrackDownloadUi>(done.size + inProgress.size)
        done.forEach { id -> result[id] = TrackDownloadUi.Downloaded }
        inProgress.forEach { (id, progress) ->
            result[id] = when (progress.state) {
                DownloadState.QUEUED -> TrackDownloadUi.Downloading(0f)
                DownloadState.DOWNLOADING -> TrackDownloadUi.Downloading(progress.progress)
                DownloadState.COMPLETED -> TrackDownloadUi.Downloaded
                DownloadState.FAILED -> TrackDownloadUi.Failed(progress.error)
            }
        }
        return result
    }

    private suspend fun writeToFile(
        url: String,
        destination: File,
        onProgress: (Float) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkConstants.USER_AGENT)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body ?: error("Respuesta vacía")

            val total = body.contentLength()
            val tempFile = File(destination.parentFile, "${destination.name}.part")
            var written = 0L

            body.byteStream().use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                    }
                    output.flush()
                }
            }

            if (destination.exists()) destination.delete()
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
            written
        }
    }

    private fun internalFile(track: Track, url: String): File {
        val directory = File(context.filesDir, INTERNAL_DIR)
        return File(directory, "${safeName(track)}.${extension(url)}")
    }

    private fun safeName(track: Track): String {
        val base = track.title.trim().ifBlank { DEFAULT_NAME }
        val sanitized = base.replace(INVALID_CHARS, "_").take(MAX_NAME_LENGTH)
        return "${sanitized}_${track.id.hashCode().toUInt().toString(16)}"
    }

    private fun extension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val candidate = path.substringAfterLast('.', "")
        return candidate.lowercase()
            .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
            ?: DEFAULT_EXTENSION
    }

    private companion object {
        const val TAG = "BeatlyDownload"
        const val INTERNAL_DIR = "downloads"
        const val LOCAL_DIR = "Beatly"
        const val DEFAULT_NAME = "pista"
        const val DEFAULT_EXTENSION = "mp3"
        const val MAX_NAME_LENGTH = 48
        const val BUFFER_SIZE = 8 * 1024
        val INVALID_CHARS = Regex("[^A-Za-z0-9._ -]")
    }
}
