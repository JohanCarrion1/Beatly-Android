package com.beatly.app.core.data.repository

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers, even after closing the app, which stream URL worked for each song, until that link
 * expires. A song played a moment ago starts without searching or extracting again.
 */
class StreamMemory(
    private val file: File?,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Entry(val url: String, val expiresAt: Long)

    private val entries = ConcurrentHashMap<String, Entry>()

    init {
        runCatching {
            file?.takeIf { it.exists() }?.forEachLine { line ->
                val parts = line.split('\t')
                if (parts.size == 3) {
                    val expiresAt = parts[1].toLongOrNull() ?: return@forEachLine
                    if (expiresAt > now()) entries[parts[0]] = Entry(parts[2], expiresAt)
                }
            }
        }
    }

    fun get(trackId: String): String? {
        val entry = entries[trackId] ?: return null
        if (entry.expiresAt <= now()) {
            entries.remove(trackId, entry)
            return null
        }
        return entry.url
    }

    fun put(trackId: String, url: String) {
        if (url.isBlank()) return
        val expiresAt = expiryOf(url, now())
        if (expiresAt <= now()) return
        entries[trackId] = Entry(url, expiresAt)
        save()
    }

    fun remove(trackId: String) {
        if (entries.remove(trackId) != null) save()
    }

    @Synchronized
    private fun save() {
        val target = file ?: return
        runCatching {
            val current = now()
            val kept = entries.entries.filter { it.value.expiresAt > current }
                .sortedByDescending { it.value.expiresAt }.take(MAX_ENTRIES)
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeText(kept.joinToString("\n") { "${it.key}\t${it.value.expiresAt}\t${it.value.url}" })
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    companion object {
        private const val MAX_ENTRIES = 300
        private const val MARGIN_MS = 15 * 60_000L
        private const val DEFAULT_LIFETIME_MS = 2 * 60 * 60_000L

        /** YouTube links say when they stop working (`expire=` in seconds); others get a short life. */
        fun expiryOf(url: String, now: Long): Long {
            val seconds = Regex("[?&/]expire[=/](\\d{9,11})").find(url)?.groupValues?.get(1)?.toLongOrNull()
            return if (seconds != null) seconds * 1000 - MARGIN_MS else now + DEFAULT_LIFETIME_MS
        }
    }
}
