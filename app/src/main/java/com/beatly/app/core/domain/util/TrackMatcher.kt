package com.beatly.app.core.domain.util

import java.text.Normalizer
import java.util.Locale

/** Compare recording identity, rather than accepting a title under a different artist. */
object TrackMatcher {
    fun isMatch(
        wantedTitle: String,
        candidateTitle: String,
        wantedArtist: String = "",
        candidateArtist: String = "",
    ): Boolean {
        val recordingTitle = if (titleScore(wantedTitle, candidateTitle) >= MATCH_OK) candidateTitle
            else withoutArtist(candidateTitle, wantedArtist)
        if (versions(wantedTitle) != versions(recordingTitle)) return false
        val title = titleScore(wantedTitle, recordingTitle)
        if (title < MATCH_OK) return false
        return wantedArtist.isBlank() ||
            artistScore(wantedTitle, wantedArtist, candidateTitle, candidateArtist) >= ARTIST_OK
    }

    fun score(
        wantedTitle: String,
        candidateTitle: String,
        wantedArtist: String = "",
        candidateArtist: String = "",
    ): Double {
        if (!isMatch(wantedTitle, candidateTitle, wantedArtist, candidateArtist)) return 0.0
        return maxOf(titleScore(wantedTitle, candidateTitle),
            titleScore(wantedTitle, withoutArtist(candidateTitle, wantedArtist))) * 0.6 +
            artistScore(wantedTitle, wantedArtist, candidateTitle, candidateArtist) * 0.4
    }

    fun dedupeKey(title: String, artist: String): String =
        normalize(title) + "|" + normalize(artist)

    fun titleScore(a: String, b: String): Double {
        val wanted = tokens(a)
        val candidate = tokens(b)
        if (wanted.isEmpty() || candidate.isEmpty()) return 0.0
        return wanted.intersect(candidate).size.toDouble() / maxOf(wanted.size, candidate.size)
    }

    /** Whole-token comparison: "Ana" must not match "Nirvana". */
    fun tokenContainment(wanted: String, candidate: String): Double {
        val a = tokens(wanted)
        if (a.isEmpty()) return 0.0
        return a.intersect(tokens(candidate)).size.toDouble() / a.size
    }

    fun durationBonus(wantedSeconds: Int?, candidateSeconds: Long?): Double {
        val wanted = wantedSeconds?.takeIf { it > 0 } ?: return 0.0
        val candidate = candidateSeconds?.takeIf { it > 0 } ?: return 0.0
        return if (kotlin.math.abs(wanted - candidate) <= DURATION_TOLERANCE_SECONDS) 0.05 else 0.0
    }

    fun durationMatches(wantedSeconds: Int?, candidateSeconds: Int?): Boolean {
        if (wantedSeconds == null || candidateSeconds == null) return true
        if (wantedSeconds <= 0 || candidateSeconds <= 0) return true
        return kotlin.math.abs(wantedSeconds - candidateSeconds) <=
            maxOf(DURATION_TOLERANCE_SECONDS, wantedSeconds / 10L)
    }

    fun normalize(value: String): String = rawTokens(value).filter { it !in NOISE_WORDS }.joinToString(" ")

    private fun tokens(value: String): Set<String> =
        normalize(value).split(' ').filter { it.isNotBlank() }.toSet()

    private fun artistScore(wantedTitle: String, wanted: String, title: String, artist: String): Double =
        if (wanted.isBlank() || normalize(wanted).replace(" ", "") == normalize(artist).replace(" ", "")) 1.0 else maxOf(
            tokenContainment(wanted, artist),
            tokenContainment(wanted, withoutArtist(title, wantedTitle)),
        )

    private fun withoutArtist(title: String, artist: String): String {
        if (artist.isBlank()) return title
        val normalized = " " + normalize(title) + " "
        val name = normalize(artist)
        return if (name.isBlank()) title else normalized
            .replace(" " + name + " ", " ")
            .replace(" " + name.replace(" ", "") + " ", " ").trim()
    }

    // Keep bracketed content: "(Cover)" and "(Live)" distinguish recordings.
    private fun rawTokens(value: String): List<String> {
        val text = Normalizer.normalize(value.lowercase(Locale.ROOT)
            .replace(Regex("\\b(?:official\\s+)?music\\s+video\\b"), " ")
            .replace("vevo", " "), Normalizer.Form.NFD)
        val cleaned = buildString {
            for (c in text) {
                if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
                append(if (c.isLetterOrDigit()) c else ' ')
            }
        }
        return cleaned.split(' ').filter { it.isNotBlank() }
    }

    private fun versions(title: String): Set<String> {
        val words = rawTokens(title)
        return buildSet {
            for (word in words) VERSION_WORDS[word]?.let { add(it) }
            if (words.windowed(2).any { it == listOf("en", "vivo") }) add("live")
        }
    }

    const val MATCH_OK = 0.85
    const val DURATION_TOLERANCE_SECONDS = 20L
    private const val ARTIST_OK = 0.8
    private val VERSION_WORDS = mapOf(
        "cover" to "cover", "karaoke" to "karaoke", "instrumental" to "instrumental",
        "remix" to "remix", "live" to "live", "acoustic" to "acoustic", "acustico" to "acoustic",
        "slowed" to "slowed", "sped" to "sped", "nightcore" to "nightcore",
    )
    private val NOISE_WORDS = setOf(
        "official", "oficial", "video", "audio", "lyrics", "lyric", "letra", "letras",
        "videoclip", "visualizer", "remastered", "remaster", "hd", "hq", "4k", "mv",
        "subtitulado", "topic", "vevo",
    )
}
