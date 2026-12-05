package com.beatly.app.core.data.sync

import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.local.dao.LikedTrackDao
import com.beatly.app.core.data.local.dao.PlaylistDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import com.beatly.app.core.domain.model.TrackSource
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
import kotlinx.coroutines.flow.map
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

/**
 * Mantiene los me gusta y las listas del teléfono iguales a los de la cuenta en Supabase.
 * Primero lo local, luego se une con la nube (nada se pierde en la primera sincronización) y
 * después se propagan los cambios y los borrados en ambos sentidos (ver [SyncPlanner]).
 * Las descargas y la caché de audio no se sincronizan: son archivos de este teléfono.
 */
class LibrarySync(
    private val auth: SupabaseAuth,
    private val remote: SupabaseLibraryClient,
    private val tracks: TrackDao,
    private val likes: LikedTrackDao,
    private val playlists: PlaylistDao,
    private val baseStore: SyncBaseStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private val retry = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val lock = Mutex()
    private var started = false

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        val changes = combine(
            auth.hasSession,
            likes.observeStamp(),
            playlists.observeStamp(),
        ) { has, a, b -> Triple(has, a, b) }
            .distinctUntilChanged()
            .debounce(2_500)
            .map { }
        scope.launch {
            merge(changes, retry).collect { if (auth.hasSession.value) syncNow() }
        }
    }

    suspend fun syncNow() {
        lock.withLock { syncLocked() }
    }

    private suspend fun syncLocked() {
        val userId = auth.userId ?: return
        _status.value = SyncStatus.Working
        try {
            run(userId)
        } catch (offline: IOException) {
            _status.value = SyncStatus.Failed("Sin conexión; se reintentará")
            scope.launch { delay(60_000); retry.tryEmit(Unit) }
        } catch (e: SyncException) {
            _status.value = SyncStatus.Failed(e.message ?: "No se pudo sincronizar")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _status.value = SyncStatus.Failed("No se pudo sincronizar")
        }
    }

    private suspend fun run(userId: String) {
        val base = baseStore.load().let { if (it.userId == userId) it else SyncBase(userId) }

        // ---- Me gusta ----
        val localLikes = likes.all().associate { it.trackId to it.likedAt.toString() }
        val cloudLikeRows = remote.likes().associateBy { it.trackId }
        val cloudLikes = cloudLikeRows.mapValues { it.value.likedAt.toString() }

        // ---- Listas ----
        val localLists = playlists.allPlaylists()
        val entries = playlists.allEntries().groupBy { it.playlistId }
        val localByKey = localLists.associateBy { it.createdAt.toString() }
        val localPrint = localLists.associate { p ->
            p.createdAt.toString() to print(p.name, entries[p.id].orEmpty().sortedBy { it.position }.map { it.trackId })
        }
        val cloudListRows = remote.playlists().associateBy { it.createdAt.toString() }
        val cloudPrint = cloudListRows.mapValues { print(it.value.name, it.value.tracks.map { t -> t.id }) }

        val likePlan = SyncPlanner.plan(localLikes, cloudLikes, base.likes)
        val listPlan = SyncPlanner.plan(localPrint, cloudPrint, base.playlists)
        val failedLikes = mutableSetOf<String>()
        val failedLists = mutableSetOf<String>()

        // Lo que baja de la nube
        for ((id, action) in likePlan) when (action) {
            SyncAction.PULL -> {
                val row = cloudLikeRows[id]
                if (row == null || !saveTrack(row.track)) failedLikes += id
                else likes.insert(LikedTrackEntity(id, row.likedAt))
            }
            SyncAction.DELETE_LOCAL -> likes.delete(id)
            else -> Unit
        }
        for ((key, action) in listPlan) when (action) {
            SyncAction.PULL -> {
                val row = cloudListRows[key]
                if (row == null) failedLists += key else pullPlaylist(localByKey[key], row)
            }
            SyncAction.DELETE_LOCAL -> localByKey[key]?.let { playlists.deletePlaylist(it.id) }
            else -> Unit
        }

        // Lo que sube a la nube
        val pushIds = likePlan.filterValues { it == SyncAction.PUSH }.keys.toList()
        val pushRows = pushIds.chunked(400).flatMap { tracks.getByIds(it) }.associateBy { it.id }
        val likeRows = pushIds.mapNotNull { id ->
            val track = pushRows[id]
            if (track == null) { failedLikes += id; null }
            else CloudLike(trackId = id, track = track.toCloud(), likedAt = localLikes.getValue(id).toLong())
        }
        remoteStep(failedLikes, likeRows.map { it.trackId }) { remote.upsertLikes(likeRows) }
        val unliked = likePlan.filterValues { it == SyncAction.DELETE_CLOUD }.keys
        remoteStep(failedLikes, unliked) { remote.deleteLikes(unliked) }

        val listRows = listPlan.filterValues { it == SyncAction.PUSH }.keys.mapNotNull { key ->
            val p = localByKey[key] ?: return@mapNotNull null
            val ids = entries[p.id].orEmpty().sortedBy { it.position }.map { it.trackId }
            val byId = ids.chunked(400).flatMap { tracks.getByIds(it) }.associateBy { it.id }
            CloudPlaylist(createdAt = p.createdAt, name = p.name, tracks = ids.mapNotNull { byId[it]?.toCloud() })
        }
        remoteStep(failedLists, listRows.map { it.createdAt.toString() }) { remote.upsertPlaylists(listRows) }
        val deletedLists = listPlan.filterValues { it == SyncAction.DELETE_CLOUD }.keys
        remoteStep(failedLists, deletedLists) { remote.deletePlaylists(deletedLists.map { it.toLong() }) }

        // Lo local puede haber cambiado al bajar cosas: la nueva base se calcula con lo que quedó.
        val afterLikes = likes.all().associate { it.trackId to it.likedAt.toString() }
        val afterLists = playlists.allPlaylists().let { all ->
            val e = playlists.allEntries().groupBy { it.playlistId }
            all.associate { p -> p.createdAt.toString() to print(p.name, e[p.id].orEmpty().sortedBy { it.position }.map { it.trackId }) }
        }
        baseStore.save(
            SyncBase(
                userId = userId,
                likes = SyncPlanner.newBase(afterLikes, cloudLikes + likePlan.pulled(afterLikes), likePlan, failedLikes),
                playlists = SyncPlanner.newBase(afterLists, cloudPrint + listPlan.pulled(afterLists), listPlan, failedLists),
            ),
        )
        _status.value = SyncStatus.Done(clock(), afterLikes.size, afterLists.size)
    }

    /** Lo que bajó de la nube se anota como quedó en el teléfono (por si alguna canción no se pudo guardar). */
    private fun Map<String, SyncAction>.pulled(local: Map<String, String>): Map<String, String> =
        filterValues { it == SyncAction.PULL }.keys.mapNotNull { k -> local[k]?.let { k to it } }.toMap()

    /** Ejecuta un paso contra la nube; si el servidor lo rechaza, esas claves se reintentan luego. */
    private suspend fun remoteStep(failed: MutableSet<String>, keys: Collection<String>, block: suspend () -> Unit) {
        if (keys.isEmpty()) return
        try {
            block()
        } catch (e: SyncException) {
            failed += keys
        }
    }

    private suspend fun pullPlaylist(local: PlaylistEntity?, row: CloudPlaylist) {
        val id = if (local == null) {
            playlists.insertPlaylist(PlaylistEntity(name = row.name, createdAt = row.createdAt))
        } else {
            playlists.rename(local.id, row.name)
            playlists.clearTracks(local.id)
            local.id
        }
        row.tracks.forEachIndexed { index, t ->
            if (saveTrack(t)) playlists.insertPlaylistTrack(PlaylistTrackEntity(id, t.id, index))
        }
    }

    /** Guarda la canción si aún no existe localmente. False si su fuente no es conocida. */
    private suspend fun saveTrack(t: CloudTrack): Boolean {
        if (tracks.getById(t.id) != null) return true
        val source = runCatching { TrackSource.valueOf(t.source) }.getOrNull() ?: return false
        tracks.upsert(
            TrackEntity(t.id, t.title, t.artist, t.audioUrl, t.artworkUrl, t.durationSeconds, source, clock()),
        )
        return true
    }

    private fun TrackEntity.toCloud() = CloudTrack(id, title, artist, audioUrl, artworkUrl, durationSeconds, source.name)

    private fun print(name: String, ids: List<String>) = name + "|" + ids.joinToString(",")
}
