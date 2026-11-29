package com.beatly.app.core.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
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
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class DownloadManager(
    private val context: Context,
    private val covers: CoverStore,
    private val coverFetcher: CoverFetcher,
    private val audioCache: com.beatly.app.core.player.AudioCache,
    private val downloadRepository: DownloadRepository,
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
        scope.launch(Dispatchers.IO) { fetchMissingCovers() }
    }

    fun download(track: Track, type: DownloadType = DownloadType.INTERNAL) {
        if (jobs[track.id]?.isActive == true) return

        active.update { it + (track.id to DownloadProgress(track.id, DownloadState.QUEUED)) }

        jobs[track.id] = scope.launch {
            try {
                val message = withContext(Dispatchers.IO) { save(track, type) }
                active.update { it - track.id }
                notify(message)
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
                notify("No se pudo descargar «${track.title}»: ${error.message ?: "inténtalo de nuevo"}")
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

    /**
     * Baja el audio con la misma caché persistente que la reproducción, consigue la portada y lo
     * guarda donde se pidió. Devuelve el aviso para el usuario.
     */
    private suspend fun save(track: Track, type: DownloadType): String {
        val work = File(context.cacheDir, "beatly-dl/${track.id.hashCode().toUInt().toString(16)}")
        work.deleteRecursively()
        work.mkdirs()
        try {
            var audio = File(work, "audio")
            saveAudio(track, audio) { fraction ->
                active.update {
                    it + (track.id to DownloadProgress(track.id, DownloadState.DOWNLOADING, fraction))
                }
            }
            var format = formatOf(audio)
            // Una lista de transmisión no sirve como archivo y WebM no admite portada: probar otra fuente.
            if (format == null || (format == AudioFormat.WEBM && type == DownloadType.LOCAL)) {
                val other = File(work, "audio-alternative")
                val otherFormat = alternativeAudio(track, other)
                if (otherFormat != null && (format == null || otherFormat != AudioFormat.WEBM)) {
                    audio = other
                    format = otherFormat
                }
            }
            if (format == null) error("Esta fuente no permite guardar la canción")

            val cover = coverFetcher.fetch(track) ?: covers.read(track.id)
            // La portada se guarda antes que la descarga para que aparezca junto con ella.
            if (cover != null) runCatching { covers.save(track.id, cover) }

            val previous = downloadRepository.observeDownload(track.id).first()
            val message: String
            val path: String
            val uri: String
            if (type == DownloadType.INTERNAL) {
                val destination = File(File(context.filesDir, INTERNAL_DIR), "${safeName(track)}.${format.extension}")
                move(audio, destination)
                path = destination.absolutePath
                uri = Uri.fromFile(destination).toString()
                message = "«${track.title}» descargada en Beatly" +
                    if (cover == null) " (sin portada: no se pudo obtener)" else ""
            } else {
                val (file, tagged) = prepareForPhone(work, audio, format, track, cover)
                path = publishToMusicLibrary(file, displayFileName(track, format.extension), format.mime, track)
                uri = path
                message = "«${track.title}» guardada en Música/Beatly" + when {
                    cover == null -> " (sin portada: no se pudo obtener)"
                    !tagged -> " (este formato no admite portada dentro del archivo)"
                    else -> " con su portada"
                }
            }
            downloadRepository.saveDownload(
                track = track.copy(previewOnly = false),
                type = type,
                filePath = path,
                localUri = uri,
            )
            // Al cambiar entre interno y local (o repetir la descarga) no queda el archivo anterior.
            previous?.filePath?.takeIf { it != path }?.let(::deleteStored)
            Log.d(TAG, "Descarga lista: $path")
            return message
        } finally {
            work.deleteRecursively()
        }
    }

    /** Deja el audio listo para otros reproductores: M4A normal, con título, artista y portada. */
    private fun prepareForPhone(
        work: File,
        audio: File,
        format: AudioFormat,
        track: Track,
        cover: ByteArray?,
    ): Pair<File, Boolean> {
        var source = audio
        if (format == AudioFormat.M4A && runCatching { Mp4Tagger.isFragmented(audio) }.getOrDefault(false)) {
            val remuxed = File(work, "remuxed.m4a")
            if (Mp4Remuxer.remux(audio, remuxed)) source = remuxed
        }
        val tagged = File(work, "tagged.${format.extension}")
        val tags = AudioTags(track.title, track.artist, track.album, cover)
        val done = runCatching { AudioTagger.tag(format, source, tagged, tags) }
            .onFailure { Log.w(TAG, "No se pudo etiquetar ${track.id}", it) }
            .getOrDefault(false)
        return (if (done) tagged else source) to done
    }

    private suspend fun alternativeAudio(track: Track, destination: File): AudioFormat? = try {
        if (audioCache.refresh(track)) {
            // Sin esto se volvería a leer de la caché el mismo audio que no sirvió.
            audioCache.invalidate(track.id)
            audioCache.save(track, destination)
            formatOf(destination)
        } else {
            null
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "Sin fuente alternativa para ${track.id}: ${error.message}")
        null
    }

    /** Las descargas hechas con versiones anteriores no guardaban la portada: se completan solas. */
    private suspend fun fetchMissingCovers() {
        downloadRepository.observeDownloads().first()
            .filter { covers.uriFor(it.id) == null }
            .forEach { track ->
                runCatching { coverFetcher.fetch(track)?.let { covers.save(track.id, it) } }
            }
    }

    private suspend fun notify(message: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun formatOf(file: File): AudioFormat? = file.inputStream().use { input ->
        val header = ByteArray(32)
        val count = input.read(header)
        AudioTagger.detect(header.copyOf(count.coerceAtLeast(0)))
    }

    private fun move(source: File, destination: File) {
        destination.parentFile?.mkdirs()
        if (!source.renameTo(destination)) source.copyTo(destination, overwrite = true)
    }

    private fun displayFileName(track: Track, extension: String): String {
        val title = clean(track.title, MAX_NAME_LENGTH).ifBlank { DEFAULT_NAME }
        val artist = clean(track.artist, MAX_ARTIST_LENGTH)
        return if (artist.isBlank()) "$title.$extension" else "$title - $artist.$extension"
    }

    /** Quita solo lo que un nombre de archivo no admite; tildes y eñes se quedan. */
    private fun clean(text: String, length: Int): String =
        text.replace(INVALID_CHARS, "_").trim().trimStart('.').take(length).trim()

    /**
     * Guarda el archivo en la música pública del teléfono (Music/Beatly). Android 10+ usa MediaStore
     * (sin permisos); en versiones anteriores escribe en la carpeta Music pública y la indexa.
     */
    private fun publishToMusicLibrary(
        source: File,
        fileName: String,
        mime: String,
        track: Track,
    ): String = try {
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
            val uri = resolver.insert(collection, values) ?: error("el teléfono rechazó el archivo")
            try {
                resolver.openOutputStream(uri)?.use { output -> source.inputStream().use { it.copyTo(output) } }
                    ?: error("no se pudo escribir el archivo")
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
            if (!dir.exists() && !dir.mkdirs()) error("sin permiso para crear la carpeta de música")
            var destination = File(dir, fileName)
            var index = 1
            while (destination.exists()) {
                destination = File(dir, "${fileName.substringBeforeLast('.')} (${index++}).${fileName.substringAfterLast('.')}")
            }
            source.copyTo(destination)
            MediaScannerConnection.scanFile(context, arrayOf(destination.absolutePath), arrayOf(mime), null)
            Uri.fromFile(destination).toString()
        }
    } catch (error: Exception) {
        throw IOException("No se pudo guardar en la música del teléfono (${error.message})", error)
    }

    /** Borra una descarga: content:// (música moderna) o ruta de archivo tradicional. */
    private fun deleteStored(path: String) {
        if (path.startsWith("content://")) {
            runCatching { context.contentResolver.delete(Uri.parse(path), null, null) }
        } else {
            val file = if (path.startsWith("file:")) Uri.parse(path).path.orEmpty() else path
            runCatching { File(file).delete() }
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

    private suspend fun saveAudio(track: Track, file: File, progress: (Float) -> Unit) {
        try {
            audioCache.save(track, file, progress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            if (!audioCache.refresh(track)) throw error
            audioCache.save(track, file, progress)
        }
    }

    private fun safeName(track: Track): String {
        val base = clean(track.title, MAX_NAME_LENGTH).ifBlank { DEFAULT_NAME }
        return "${base}_${track.id.hashCode().toUInt().toString(16)}"
    }

    private companion object {
        const val TAG = "BeatlyDownload"
        const val INTERNAL_DIR = "downloads"
        const val LOCAL_DIR = "Beatly"
        const val MUSIC_RELATIVE_PATH = "Music/Beatly"
        const val UNKNOWN_ARTIST = "Artista desconocido"
        const val DEFAULT_NAME = "pista"
        const val MAX_NAME_LENGTH = 48
        const val MAX_ARTIST_LENGTH = 24
        val INVALID_CHARS = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")
    }
}
