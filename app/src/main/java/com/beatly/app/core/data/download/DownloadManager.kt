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
import com.beatly.app.core.domain.model.Download
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.player.NoAudioException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class DownloadManager internal constructor(
    private val context: Context,
    private val covers: CoverStore,
    private val trackCovers: TrackCovers,
    private val audioCache: com.beatly.app.core.player.AudioCache,
    private val downloadRepository: DownloadRepository,
    private val scope: CoroutineScope,
) {
    private val active = MutableStateFlow<Map<String, TrackDownloadUi>>(emptyMap())
    private val completedIds = MutableStateFlow<Set<String>>(emptySet())
    private val jobs = ConcurrentHashMap<String, Job>()
    private val batches = ConcurrentHashMap<Long, Job>()
    private val _activePlaylists = MutableStateFlow<Set<Long>>(emptySet())

    val activePlaylists = _activePlaylists.asStateFlow()
    private val _favoritesDownloadProgress = MutableStateFlow<FavoritesDownloadProgress?>(null)
    internal val favoritesDownloadProgress = _favoritesDownloadProgress.asStateFlow()
    private val notifications = DownloadNotifications(context)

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
        enqueue(track, type)
    }

    fun saveFromPlayback(track: Track, type: DownloadType) {
        if (type == DownloadType.INTERNAL && track.id in completedIds.value) return
        if (type == DownloadType.LOCAL && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        enqueue(track, type, automatic = true)
    }

    fun downloadPlaylist(playlistId: Long, tracks: List<Track>) {
        val batch = scope.launch(start = CoroutineStart.LAZY) {
            try {
                for (track in tracks.distinctBy(Track::id)) {
                    if (track.id !in completedIds.value) enqueue(track, DownloadType.INTERNAL).join()
                }
            } finally {
                _activePlaylists.update { it - playlistId }
            }
        }
        startBatch(playlistId, batch) { _activePlaylists.update { it + playlistId } }
    }

    internal fun downloadLocalFavorites(tracks: List<Track>, type: DownloadType) {
        val unique = tracks.distinctBy(Track::id)
        val initial = FavoritesDownloadProgress(total = unique.size)
        val batch = scope.launch(start = CoroutineStart.LAZY) {
            try {
                var progress = initial
                for (track in unique) {
                    val existing = downloadRepository.observeDownload(track.id).first()
                    progress = when {
                        existing != null && existing.satisfies(type) -> progress.copy(alreadySaved = progress.alreadySaved + 1)
                        !listOf(track.localUri, existing?.localUri, existing?.filePath).any { it.isLocalAudioLocation() } ->
                            progress.copy(unavailable = progress.unavailable + 1)
                        else -> {
                            enqueue(track, type, localOnly = true).join()
                            val current = downloadRepository.observeDownload(track.id).first()
                            if (current != null && current.satisfies(type)) {
                                progress.copy(saved = progress.saved + 1)
                            } else {
                                progress.copy(failed = progress.failed + 1)
                            }
                        }
                    }
                    _favoritesDownloadProgress.value = progress
                }
            } finally {
                _favoritesDownloadProgress.update { it?.copy(running = false) }
            }
        }
        startBatch(FAVORITES_BATCH_ID, batch) { _favoritesDownloadProgress.value = initial }
    }

    private fun Download.satisfies(type: DownloadType): Boolean =
        type == DownloadType.INTERNAL || this.type == type

    private fun startBatch(playlistId: Long, batch: Job, onStart: () -> Unit) {
        if (batches.putIfAbsent(playlistId, batch) != null) {
            batch.cancel()
            return
        }
        onStart()
        batch.invokeOnCompletion { batches.remove(playlistId, batch) }
        batch.start()
    }

    private fun enqueue(
        track: Track,
        type: DownloadType,
        automatic: Boolean = false,
        localOnly: Boolean = false,
    ): Job {
        val notifyPerTrack = !automatic && !localOnly
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val previous = downloadRepository.observeDownload(track.id).first()
                // A background save must not replace a manual export or reconvert an existing MP3.
                if (automatic && previous != null &&
                    (type == DownloadType.INTERNAL || previous.type == DownloadType.LOCAL)
                ) return@launch

                if (localOnly && previous != null && previous.satisfies(type)) return@launch

                val progress: (DownloadPhase, Float?) -> Unit = { phase, fraction ->
                    report(track, phase, fraction, notifyProgress = notifyPerTrack)
                }
                progress(DownloadPhase.PREPARING, null)
                val message = withContext(Dispatchers.IO) {
                    save(track, type, previous, automatic, localOnly, progress)
                }
                completedIds.update { it + track.id }
                active.update { it - track.id }
                if (notifyPerTrack) {
                    notifications.finished(track, message)
                    notify(message)
                }
            } catch (cancelled: CancellationException) {
                active.update { it - track.id }
                if (notifyPerTrack) notifications.cancel(track.id)
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Fallo al descargar ${track.id}", error)
                val message = error.message ?: "No se pudo descargar"
                if (automatic) {
                    active.update { it - track.id }
                } else {
                    active.update { it + (track.id to TrackDownloadUi.Failed(message)) }
                    if (notifyPerTrack) {
                        notifications.finished(track, message)
                        notify("No se pudo guardar «${track.title}». $message")
                    }
                }
            }
        }
        val existing = jobs.putIfAbsent(track.id, job)
        if (existing != null) {
            job.cancel()
            return existing
        }
        job.invokeOnCompletion { jobs.remove(track.id, job) }
        job.start()
        return job
    }

    fun cancel(trackId: String) {
        jobs[trackId]?.cancel()
    }

    fun remove(trackId: String) {
        scope.launch {
            jobs[trackId]?.cancelAndJoin()
            val download = downloadRepository.observeDownload(trackId).first()
            download?.filePath?.let { path -> deleteStored(path) }
            downloadRepository.removeDownload(trackId)
            notifications.cancel(trackId)
            active.update { it - trackId }
        }
    }

    fun clearAll() {
        scope.launch {
            val queued = batches.values.toList()
            queued.forEach { it.cancel() }
            queued.forEach { it.join() }
            val running = jobs.values.toList()
            running.forEach { it.cancel() }
            running.forEach { it.join() }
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
    private suspend fun save(
        track: Track,
        type: DownloadType,
        previous: Download?,
        automatic: Boolean,
        localOnly: Boolean,
        progress: (DownloadPhase, Float?) -> Unit,
    ): String = coroutineScope {
        val parent = File(context.cacheDir, "beatly-dl").apply { mkdirs() }
        val work = java.nio.file.Files.createTempDirectory(parent.toPath(), "song-").toFile()
        try {
            val coverLookup = if (!localOnly && type == DownloadType.LOCAL && covers.uriFor(track.id) == null) {
                async { saveCover(track) }
            } else null
            var audio = File(work, "audio")
            val savedUri = track.localUri?.takeIf(String::isNotBlank)
                ?: previous?.localUri?.takeIf(String::isNotBlank)
                ?: previous?.filePath
            val copied = if (localOnly) {
                listOf(previous?.localUri, previous?.filePath, track.localUri).distinct()
                    .any { it.isLocalAudioLocation() && copyExisting(it, audio) }
            } else {
                copyExisting(savedUri, audio)
            }
            if (!copied) {
                if (localOnly) throw IOException("No se pudo abrir el archivo local")
                val source = track.copy(localUri = null)
                val transfer: (Float?) -> Unit = { progress(DownloadPhase.TRANSFERRING, it) }
                if (automatic) audioCache.save(source, audio, onlyCached = true, progress = transfer)
                else saveAudio(source, audio, transfer)
            }
            val format = formatOf(audio) ?: run {
                if (localOnly) throw IOException("Formato de audio local no compatible")
                if (automatic) throw IOException("Formato de audio en caché no compatible")
                audio = File(work, "audio-alternative")
                alternativeAudio(track.copy(localUri = null), audio) { progress(DownloadPhase.TRANSFERRING, it) }
                    ?: throw IOException("Esta fuente no permite guardar la canción")
            }

            var embeddedCover = false
            val path = if (type == DownloadType.LOCAL) {
                val mp3 = convertToMp3(work, audio, progress)
                if (covers.uriFor(track.id) == null) {
                    if (coverLookup?.isCompleted == false) progress(DownloadPhase.COVER, null)
                    coverLookup?.await()
                    if (covers.uriFor(track.id) == null) {
                        // The downloaded file may contain artwork even when its URL is unavailable.
                        trackCovers.saveEmbedded(track, audio)
                    }
                }
                val cover = covers.read(track.id)
                embeddedCover = cover != null
                progress(DownloadPhase.SAVING, null)
                val file = tagMp3(work, mp3, track, cover)
                currentCoroutineContext().ensureActive()
                publishToMusicLibrary(file, displayFileName(track, AudioFormat.MP3.extension), AudioFormat.MP3.mime, track)
            } else {
                progress(DownloadPhase.SAVING, null)
                val destination = File(File(context.filesDir, INTERNAL_DIR), "${work.name}.${format.extension}")
                move(audio, destination)
                Uri.fromFile(destination).toString()
            }

            // Commit the new file before deleting an older export or download of the same song.
            withContext(NonCancellable) {
                try {
                    downloadRepository.saveDownload(
                        track = track.copy(previewOnly = false),
                        type = type,
                        filePath = path,
                        localUri = path,
                    )
                } catch (error: Exception) {
                    deleteStored(path)
                    throw error
                }
                previous?.filePath?.takeIf { it != path }?.let(::deleteStored)
            }
            if (type == DownloadType.INTERNAL) {
                if (localOnly) {
                    trackCovers.saveEmbedded(track, File(Uri.parse(path).path.orEmpty()))
                } else {
                    scope.launch(Dispatchers.IO) { saveCover(track.copy(localUri = path)) }
                }
                return@coroutineScope "«${track.title}» disponible sin conexión en la app"
            }
            if (embeddedCover) "MP3 con portada guardado en Música/Beatly"
            else "MP3 guardado en Música/Beatly. Portada no disponible"
        } finally {
            work.deleteRecursively()
        }
    }

    private suspend fun copyExisting(savedUri: String?, target: File): Boolean {
        if (savedUri.isNullOrBlank()) return false
        return try {
            val uri = Uri.parse(savedUri)
            val input = if (uri.scheme == null) File(savedUri).inputStream()
            else context.contentResolver.openInputStream(uri) ?: return false
            input.use { source ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            target.length() > 0
        } catch (_: FileNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private suspend fun saveCover(track: Track, audio: File? = null) {
        try {
            withTimeoutOrNull(12_000) { trackCovers.saveIfMissing(track, audio) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo guardar la portada de ${track.id}", error)
        }
    }

    private suspend fun convertToMp3(
        work: File,
        audio: File,
        progress: (DownloadPhase, Float?) -> Unit,
    ): File {
        val mp3 = if (AudioTagger.isMp3(audio)) audio else File(work, "converted.mp3").also {
            progress(DownloadPhase.CONVERTING, null)
            Mp3Transcoder.convert(audio, it) { fraction -> progress(DownloadPhase.CONVERTING, fraction) }
        }
        if (!AudioTagger.isMp3(mp3)) throw IOException("La conversión no produjo un archivo MP3 válido")
        return mp3
    }

    private fun tagMp3(work: File, mp3: File, track: Track, cover: ByteArray?): File {
        val tagged = File(work, "tagged.mp3")
        if (!AudioTagger.tag(AudioFormat.MP3, mp3, tagged, AudioTags(track.title, track.artist, track.album, cover))) {
            throw IOException("No se pudo incrustar la portada")
        }
        return tagged
    }

    private suspend fun alternativeAudio(
        track: Track,
        destination: File,
        progress: (Float?) -> Unit,
    ): AudioFormat? = try {
        if (audioCache.refresh(track)) {
            audioCache.save(track, destination, skipCache = true, progress = progress)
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
                try {
                    trackCovers.saveIfMissing(track)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "No se pudo recuperar la portada de ${track.id}", error)
                }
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
        inProgress: Map<String, TrackDownloadUi>,
    ): Map<String, TrackDownloadUi> {
        val result = HashMap<String, TrackDownloadUi>(done.size + inProgress.size)
        done.forEach { id -> result[id] = TrackDownloadUi.Downloaded }
        result.putAll(inProgress)
        return result
    }

    private fun report(track: Track, phase: DownloadPhase, fraction: Float?, notifyProgress: Boolean) {
        val state = TrackDownloadUi.Downloading(phase, fraction?.let { (it * 100).toInt().coerceIn(0, 99) })
        if (active.value[track.id] == state) return
        active.update { it + (track.id to state) }
        if (notifyProgress) notifications.progress(track, state)
    }

    private suspend fun saveAudio(track: Track, file: File, progress: (Float?) -> Unit) {
        try {
            audioCache.save(track, file, progress = progress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            if (error is NoAudioException || !audioCache.refresh(track)) throw error
            audioCache.save(track, file, skipCache = true, progress = progress)
        }
    }

    private companion object {
        const val TAG = "BeatlyDownload"
        const val FAVORITES_BATCH_ID = Long.MIN_VALUE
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
