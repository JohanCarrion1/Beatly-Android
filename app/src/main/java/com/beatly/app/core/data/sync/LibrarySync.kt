package com.beatly.app.core.data.sync

import androidx.room.withTransaction
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.local.BeatlyDatabase
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Working : SyncStatus
    data class Done(val atMs: Long, val likes: Int, val playlists: Int) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/** Synchronizes the local library in both directions and retains unconfirmed changes for retry. */
class LibrarySync(
    private val auth: SupabaseAuth,
    private val remote: SupabaseLibraryClient,
    private val database: BeatlyDatabase,
    private val baseStore: SyncBaseStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val tracks = database.trackDao()
    private val likes = database.likedTrackDao()
    private val playlists = database.playlistDao()
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private val manual = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val lock = Mutex()
    private var started = false

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        val changes = combine(
            auth.activeUser,
            likes.observeEntries(),
            playlists.observePlaylists(),
            playlists.observeEntries(),
        ) { user, likes, lists, entries -> LibraryChanges(user, likes, lists, entries) }.distinctUntilChanged()
        val refresh = flow {
            while (true) {
                delay(if (status.value is SyncStatus.Failed) 25_000L else 90_000L)
                emit(Unit)
            }
        }
        scope.launch {
            merge(changes.debounce(1_500), manual, refresh).collect {
                syncNow()
            }
        }
    }

    fun requestSync() {
        manual.tryEmit(Unit)
    }

    private suspend fun syncNow() = lock.withLock {
        val userId = auth.userId
        if (userId == null) {
            _status.value = SyncStatus.Idle
            return@withLock
        }
        _status.value = SyncStatus.Working
        val base = baseStore.load().let { if (it.userId == userId) it else SyncBase(userId) }
        val errors = mutableListOf<String>()

        // Each table has its own merge. A failed read or write of likes must not block playlists.
        val newLikes = attempt(base.likes, errors) { syncLikes(userId, base.likes, errors) }
        val newLists = attempt(base.playlists, errors) { syncPlaylists(userId, base.playlists, errors) }
        if (auth.userId != userId) {
            _status.value = SyncStatus.Idle
            return@withLock
        }

        baseStore.save(SyncBase(userId = userId, likes = newLikes, playlists = newLists))
        _status.value = if (errors.isEmpty()) {
            SyncStatus.Done(clock(), newLikes.size, newLists.size)
        } else {
            SyncStatus.Failed("Sincronización pendiente · ${errors.first()}")
        }
    }

    private suspend fun syncLikes(
        userId: String,
        base: Map<String, String>,
        errors: MutableList<String>,
    ): Map<String, String> {
        val local = likes.all().associateBy { it.trackId }
        val localPrint = local.mapValues { it.value.likedAt.toString() }
        val remoteRows = remote.likes(userId).associateBy { it.trackId }
        val cloudPrint = remoteRows.mapValues { it.value.likedAt.toString() }
        val plan = SyncPlanner.plan(localPrint, cloudPrint, base)
        val failed = mutableSetOf<String>()

        val pushIds = plan.filterValues { it == SyncAction.PUSH }.keys.toList()
        for (batch in pushIds.chunked(100)) {
            val rows = tracks.getByIds(batch).associateBy { it.id }
            val payload = batch.mapNotNull { id ->
                val track = rows[id]
                if (track == null) {
                    failed += id
                    errors += "Faltan datos de un Me gusta"
                    null
                } else CloudLike(trackId = id, track = track.toCloud(), likedAt = local.getValue(id).likedAt)
            }
            val uploaded = attempt(false, errors) {
                remote.upsertLikes(userId, payload)
                true
            }
            if (!uploaded) failed += batch
        }

        val removed = plan.filterValues { it == SyncAction.DELETE_CLOUD }.keys
        val deleted = attempt(false, errors) {
            remote.deleteLikes(userId, removed)
            true
        }
        if (!deleted) failed += removed

        for ((id, action) in plan.filterValues { it == SyncAction.PULL || it == SyncAction.DELETE_LOCAL }) {
            val applied = attempt(false, errors) {
                when (action) {
                    SyncAction.PULL, SyncAction.DELETE_LOCAL -> database.withTransaction {
                        checkAccount(userId)
                        if (likes.find(id) != local[id]) throw SyncException("La biblioteca cambió durante la sincronización")
                        if (action == SyncAction.DELETE_LOCAL) likes.delete(id)
                        else {
                            val row = remoteRows.getValue(id)
                            saveTrack(row.track)
                            likes.insert(LikedTrackEntity(id, row.likedAt))
                        }
                    }
                    else -> Unit
                }
                true
            }
            if (!applied) failed += id
        }
        return SyncPlanner.newBase(localPrint, cloudPrint, plan, failed, base)
    }

    private suspend fun syncPlaylists(
        userId: String,
        base: Map<String, String>,
        errors: MutableList<String>,
    ): Map<String, String> {
        val (local, entries) = database.withTransaction {
            playlists.allPlaylists().associateBy { it.createdAt.toString() } to
                playlists.allEntries().groupBy { it.playlistId }
        }
        val localPrint = local.mapValues { (_, playlist) ->
            fingerprint(playlist.name, entries[playlist.id].orEmpty().map { it.trackId })
        }
        val remoteRows = remote.playlists(userId).associateBy { it.createdAt.toString() }
        val cloudPrint = remoteRows.mapValues { (_, playlist) ->
            fingerprint(playlist.name, playlist.tracks.map { it.id })
        }
        val plan = SyncPlanner.plan(localPrint, cloudPrint, base)
        val failed = mutableSetOf<String>()

        val pushRows = plan.filterValues { it == SyncAction.PUSH }.keys.mapNotNull { key ->
            val row = local.getValue(key)
            val ids = entries[row.id].orEmpty().map { it.trackId }
            val songs = ids.chunked(400).flatMap { tracks.getByIds(it) }.associateBy { it.id }
            if (ids.any { it !in songs }) {
                errors += "Faltan canciones de una playlist"
                failed += key
                null
            } else {
                CloudPlaylist(createdAt = row.createdAt, name = row.name,
                    tracks = ids.map { songs.getValue(it).toCloud() })
            }
        }
        // A rejected playlist cannot stop a valid playlist later in the queue.
        for (row in pushRows) {
            val uploaded = attempt(false, errors) {
                remote.upsertPlaylists(userId, listOf(row))
                true
            }
            if (!uploaded) failed += row.createdAt.toString()
        }
        val removed = plan.filterValues { it == SyncAction.DELETE_CLOUD }.keys
        val deleted = attempt(false, errors) {
            remote.deletePlaylists(userId, removed.map(String::toLong))
            true
        }
        if (!deleted) failed += removed

        for ((key, action) in plan.filterValues { it == SyncAction.PULL || it == SyncAction.DELETE_LOCAL }) {
            val playlist = local[key]
            val applied = attempt(false, errors) {
                when (action) {
                    SyncAction.PULL, SyncAction.DELETE_LOCAL -> database.withTransaction {
                        checkAccount(userId)
                        val current = playlists.findByCreatedAt(key.toLong())
                        val currentEntries = current?.let { playlists.entriesFor(it.id) }.orEmpty()
                        if (current != playlist || currentEntries != playlist?.let { entries[it.id] }.orEmpty()) {
                            throw SyncException("Una playlist cambió durante la sincronización")
                        }
                        if (action == SyncAction.PULL) pullPlaylist(playlist, remoteRows.getValue(key))
                        else playlist?.let { playlists.deletePlaylist(it.id) }
                    }
                    else -> Unit
                }
                true
            }
            if (!applied) failed += key
        }
        return SyncPlanner.newBase(localPrint, cloudPrint, plan, failed, base)
    }

    private fun checkAccount(userId: String) {
        if (auth.userId != userId) throw SyncException("La cuenta cambió durante la sincronización")
    }

    private suspend fun <T> attempt(fallback: T, errors: MutableList<String>, block: suspend () -> T): T =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errors += when (failure) {
                is IOException -> "revisa la conexión"
                is SyncException -> failure.message ?: "Supabase rechazó un cambio"
                else -> "no se pudo completar la copia"
            }
            fallback
        }

    private suspend fun pullPlaylist(local: PlaylistEntity?, row: CloudPlaylist) {
        val id = if (local == null) {
            playlists.insertPlaylist(PlaylistEntity(name = row.name, createdAt = row.createdAt))
        } else {
            playlists.rename(local.id, row.name)
            playlists.clearTracks(local.id)
            local.id
        }
        row.tracks.forEachIndexed { index, track ->
            saveTrack(track)
            playlists.insertPlaylistTrack(PlaylistTrackEntity(id, track.id, index))
        }
    }

    private suspend fun saveTrack(track: CloudTrack) {
        if (tracks.getById(track.id) != null) return
        val source = TrackSource.entries.firstOrNull { it.name == track.source }
            ?: throw SyncException("Una canción usa una fuente desconocida")
        tracks.upsert(
            TrackEntity(
                track.id, track.title, track.artist, track.audioUrl, track.artworkUrl, track.durationSeconds,
                source, clock(), album = track.album, artistId = track.artistId, albumId = track.albumId,
            ),
        )
    }

    private fun TrackEntity.toCloud() = CloudTrack(
        id, title, artist, audioUrl, artworkUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
        durationSeconds, source.name, album = album, artistId = artistId, albumId = albumId,
    )

    // Match existing saved fingerprints so upgrading does not resend or delete previously synced lists.
    private fun fingerprint(name: String, ids: List<String>) = name + "|" + ids.joinToString(",")

    private data class LibraryChanges(
        val userId: String?,
        val likes: List<LikedTrackEntity>,
        val playlists: List<PlaylistEntity>,
        val entries: List<PlaylistTrackEntity>,
    )
}
