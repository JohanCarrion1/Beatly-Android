package com.beatly.app.core.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
                if (playable.previewOnly) {
                    error("No se encontró la canción completa (solo hay vista previa de 30 s)")
                }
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
            download?.filePath?.let { path -> deleteStored(path) }
            downloadRepository.removeDownload(trackId)
            active.update { it - trackId }
        }
    }

    fun clearAll() {
        scope.launch {
            downloadRepository.observeDownloads().first().forEach { track ->
                val download = downloadRepository.observeDownload(track.id).first()
                download?.filePath?.let { path -> deleteStored(path) }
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
     * Descarga la canción AL TELÉFONO con todo incluido: la app baja el audio ella misma con sus
     * propias cabeceras (el gestor de descargas del sistema fallaba con los streams de YouTube),
     * le incrusta la portada y el título/artista DENTRO del archivo ([AudioTagger]) y la guarda en
     * la música del teléfono (Music/Beatly vía MediaStore), de modo que cualquier reproductor la
     * muestre con su portada y su información. La fila en BD apunta al archivo local, así que la
     * canción también suena sin conexión desde la propia app.
     */
    private suspend fun downloadLocal(track: Track, url: String) {
        val temp = File(context.cacheDir, "beatly_dl_${track.id.hashCode().toUInt().toString(16)}.part")
        try {
            writeToFile(url, temp) { fraction ->
                active.update {
                    it + (track.id to DownloadProgress(track.id, DownloadState.DOWNLOADING, fraction))
                }
            }
            val audio = withContext(Dispatchers.IO) { temp.readBytes() }
            val cover = fetchCover(track.artworkUrl)
            val tagged = tagAudio(audio, track, cover)
            val (ext, mime) = audioFormat(audio, url)
            val stored = publishToMusicLibrary(tagged, displayFileName(track, ext), mime, track)
                ?: error("No se pudo guardar en la música del teléfono")
            downloadRepository.saveDownload(
                track = track,
                type = DownloadType.LOCAL,
                filePath = stored,
                localUri = stored,
            )
            Log.d(TAG, "Descarga pública lista: $stored")
        } finally {
            runCatching { temp.delete() }
        }
    }

    /** Descarga la portada del artwork de la canción (i.ytimg/Deezer); si falla, se sigue sin ella. */
    private suspend fun fetchCover(url: String?): ByteArray? {
        if (url.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(
                    Request.Builder().url(url).header("User-Agent", NetworkConstants.USER_AGENT).build()
                ).execute().use { response ->
                    if (response.isSuccessful) response.body?.bytes() else null
                }
            }.getOrNull()
        }
    }

    /** Incrusta metadatos + portada cuando el formato lo permite; si algo falla, se guarda tal cual. */
    private fun tagAudio(audio: ByteArray, track: Track, cover: ByteArray?): ByteArray =
        runCatching {
            when {
                AudioTagger.isMp3(audio) ->
                    AudioTagger.tagMp3(audio, track.title, track.artist, track.album, cover)
                AudioTagger.isM4a(audio) && cover != null ->
                    AudioTagger.tagM4a(audio, cover) ?: audio
                else -> audio
            }
        }.getOrDefault(audio)

    /** Detecta el formato real por el contenido (las URLs de YouTube no traen extensión fiable). */
    private fun audioFormat(audio: ByteArray, url: String): Pair<String, String> = when {
        AudioTagger.isMp3(audio) -> "mp3" to "audio/mpeg"
        AudioTagger.isM4a(audio) -> "m4a" to "audio/mp4"
        url.contains("webm", ignoreCase = true) || url.contains("opus", ignoreCase = true) ->
            "webm" to "audio/webm"
        else -> "mp3" to "audio/mpeg"
    }

    private fun displayFileName(track: Track, extension: String): String {
        val title = track.title.trim().replace(INVALID_CHARS, "_").ifBlank { DEFAULT_NAME }.take(MAX_NAME_LENGTH)
        val artist = track.artist.trim().replace(INVALID_CHARS, "_").take(24)
        return if (artist.isBlank()) "${title}.$extension" else "${title} - $artist.$extension"
    }

    /**
     * Guarda el archivo en la música pública del teléfono. Android 10+ usa MediaStore (sin
     * permisos); en versiones anteriores escribe en la carpeta Music pública y la indexa.
     */
    private fun publishToMusicLibrary(
        bytes: ByteArray,
        fileName: String,
        mime: String,
        track: Track,
    ): String? = runCatching {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.TITLE, track.title.ifBlank { fileName })
                put(MediaStore.Audio.Media.ARTIST, track.artist.ifBlank { UNKNOWN_ARTIST })
                if (!track.album.isNullOrBlank()) put(MediaStore.Audio.Media.ALBUM, track.album)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, MUSIC_RELATIVE_PATH)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: error("MediaStore rechazó la canción")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("No se pudo escribir el audio")
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                uri.toString()
            } catch (error: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                LOCAL_DIR,
            )
            if (!dir.exists() && !dir.mkdirs()) error("No se pudo crear la carpeta de música")
            var destination = File(dir, fileName)
            if (destination.exists()) {
                val base = fileName.substringBeforeLast('.')
                val ext = fileName.substringAfterLast('.', "mp3")
                var index = 1
                while (destination.exists()) {
                    destination = File(dir, "${base} ($index).$ext")
                    index++
                }
            }
            destination.writeBytes(bytes)
            MediaScannerConnection.scanFile(context, arrayOf(destination.absolutePath), arrayOf(mime), null)
            Uri.fromFile(destination).toString()
        }
    }.getOrNull()

    /** Borra una descarga: content:// (música moderna) o ruta de archivo tradicional. */
    private fun deleteStored(path: String) {
        if (path.startsWith("content://")) {
            runCatching { context.contentResolver.delete(Uri.parse(path), null, null) }
        } else {
            runCatching { File(path).delete() }
        }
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
        const val MUSIC_RELATIVE_PATH = "Music/Beatly"
        const val UNKNOWN_ARTIST = "Artista desconocido"
        const val DEFAULT_NAME = "pista"
        const val DEFAULT_EXTENSION = "mp3"
        const val MAX_NAME_LENGTH = 48
        const val BUFFER_SIZE = 8 * 1024
        val INVALID_CHARS = Regex("[^A-Za-z0-9._ -]")
    }
}
