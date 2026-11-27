package com.beatly.app.core.common

import kotlinx.serialization.Serializable

@Serializable
data class LyricLine(val timeMs: Long, val text: String)

@Serializable
data class SongLyrics(
    val plain: String = "",
    val lines: List<LyricLine> = emptyList(),
    val instrumental: Boolean = false,
    val source: String = "LRCLIB",
) {
    fun activeIndex(positionMs: Long): Int = lines.indexOfLast { it.timeMs <= positionMs }
}

/** LRC timestamps are supplied by the lyrics provider, never estimated from line lengths. */
object LyricsTiming {
    fun matchesDuration(playingSeconds: Int?, lyricSeconds: Double?): Boolean =
        playingSeconds == null || playingSeconds <= 0 ||
            (lyricSeconds != null && kotlin.math.abs(playingSeconds - lyricSeconds) <= 3.0)
}

object LrcParser {
    private val stamp = Regex("\\[(\\d+):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("\\[offset:([+-]?\\d+)]", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<LyricLine> {
        val shift = offset.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return text.lineSequence().flatMap { row ->
            val times = stamp.findAll(row).toList()
            val words = row.replace(stamp, "").trim()
            times.asSequence().map { match ->
                val (minutes, seconds, fraction) = match.destructured
                val ms = fraction.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                LyricLine((minutes.toLong() * 60_000 + seconds.toLong() * 1000 + ms + shift).coerceAtLeast(0), words)
            }
        }.sortedBy { it.timeMs }.distinct().toList()
    }
}
