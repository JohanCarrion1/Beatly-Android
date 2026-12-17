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
        // Somebody else's rendition must not play under the artist's name, wherever it says so.
        val asked = rawTokens("$wantedTitle $wantedArtist").toSet()
        val offered = rawTokens("$candidateTitle $candidateArtist")
        if (offered.any { it in IMITATION_WORDS && it !in asked }) return false
        val titleCredit = if (isOfficialUpload(wantedArtist, candidateArtist)) primaryArtist(wantedArtist) else wantedArtist
        val recordingTitle = recordingTitle(wantedTitle, candidateTitle, titleCredit)
        // "Song | En vivo" keeps its marker even though the suffix is not part of the name.
        val suffixVersions = versions(candidateTitle.substringAfter(" | ", ""))
        if (versions(wantedTitle) != versions(recordingTitle) + suffixVersions) return false
        val title = titleScore(canonicalTitle(wantedTitle), canonicalTitle(recordingTitle))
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
        val titleCredit = if (isOfficialUpload(wantedArtist, candidateArtist)) primaryArtist(wantedArtist) else wantedArtist
        val recording = recordingTitle(wantedTitle, candidateTitle, titleCredit)
        return titleScore(canonicalTitle(wantedTitle), canonicalTitle(recording)) * 0.6 +
            artistScore(wantedTitle, wantedArtist, candidateTitle, candidateArtist) * 0.4
    }

    fun dedupeKey(title: String, artist: String): String =
        normalize(canonicalTitle(title)) + "|" + normalize(artist)

    /**
     * The name of the song without the decoration each provider adds: "(feat. X)", "- Remastered
     * 2011", "(From the film...)", "| Album name". Version markers (remix, live, cover...) stay.
     */
    fun canonicalTitle(title: String): String {
        var text = title.substringBefore(" | ").substringBefore(" || ")
        text = BRACKETS.replace(text) { match ->
            if (isDecoration(match.groupValues[1])) " " else match.value
        }
        text = TRAILING_FEAT.replace(text, " ")
        val dash = text.lastIndexOf(" - ")
        if (dash > 0 && isDecoration(text.substring(dash + 3))) text = text.substring(0, dash)
        return text.trim().ifBlank { title }
    }

    fun primaryArtist(credit: String): String = credit.split(PRIMARY_CREDIT, limit = 2).first().trim()

    /** True when [uploader] is the artist's own channel ("Artist", "Artist - Topic", "ArtistVEVO"). */
    fun isOfficialUpload(wantedArtist: String, uploader: String): Boolean {
        val wanted = compact(wantedArtist)
        if (wanted.isEmpty()) return false
        val channel = compact(uploader)
        fun matches(artist: String) = artist.isNotEmpty() && (
            channel == artist || channel == artist + "music" ||
                channel == artist + "official" || channel == artist + "oficial"
            )
        return matches(wanted) || matches(compact(primaryArtist(wantedArtist)))
    }

    /**
     * Official videos often add an intro or outro, so the artist's own channel gets a wider
     * duration window than a stranger's upload.
     */
    fun acceptsDuration(
        wantedSeconds: Int?,
        candidateSeconds: Int?,
        wantedArtist: String,
        uploader: String,
    ): Boolean {
        if (durationMatches(wantedSeconds, candidateSeconds)) return true
        if (!isOfficialUpload(wantedArtist, uploader)) return false
        return kotlin.math.abs(wantedSeconds!! - candidateSeconds!!) <= OFFICIAL_TOLERANCE_SECONDS
    }

    /**
     * Last resort, once no upload matches the length: the artist's own upload of the same title and
     * version with a longer intro or outro. Previews and short clips never qualify.
     */
    fun acceptsBackupDuration(wantedSeconds: Int?, candidateSeconds: Int?): Boolean {
        if (durationMatches(wantedSeconds, candidateSeconds)) return true
        val wanted = wantedSeconds!!
        val candidate = candidateSeconds!!
        if (candidate < MIN_FULL_SONG_SECONDS) return false
        return kotlin.math.abs(wanted - candidate) <= minOf(BACKUP_TOLERANCE_SECONDS, wanted * 2 / 5)
    }

    /**
     * Final fallback for a song nobody uploaded with its exact length: same title, artist and
     * version, and a duration that still looks like the full song (never a preview or a clip).
     */
    fun acceptsLooseDuration(wantedSeconds: Int?, candidateSeconds: Int?): Boolean {
        if (durationMatches(wantedSeconds, candidateSeconds)) return true
        val wanted = wantedSeconds ?: return true
        val candidate = candidateSeconds ?: return true
        return candidate >= MIN_FULL_SONG_SECONDS && candidate * 10 >= wanted * 6 && candidate * 10 <= wanted * 18
    }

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

    private fun artistScore(wantedTitle: String, wanted: String, title: String, artist: String): Double {
        if (wanted.isBlank() || compact(wanted) == compact(artist)) return 1.0
        val credited = maxOf(
            tokenContainment(wanted, artist),
            tokenContainment(wanted, withoutArtist(title, wantedTitle)),
        )
        if (credited >= ARTIST_OK) return credited
        // A collaboration can be published on the primary artist's channel.
        return if (isOfficialUpload(wanted, artist)) 1.0 else credited
    }

    private fun withoutArtist(title: String, artist: String): String {
        if (artist.isBlank()) return title
        val normalized = " " + normalize(title) + " "
        val name = normalize(artist)
        return if (name.isBlank()) title else normalized
            .replace(" " + name + " ", " ")
            .replace(" " + name.replace(" ", "") + " ", " ").trim()
    }

    private fun compact(value: String): String = normalize(value).replace(" ", "")

    private fun isDecoration(content: String): Boolean {
        val words = rawTokens(content)
        if (words.isEmpty()) return false
        if (words.any { it in VERSION_WORDS }) return words.first() in FEAT_WORDS
        return words.first() in FEAT_WORDS || words.first() == "from" ||
            words.any { it in DECORATION_WORDS }
    }

    /**
     * Video titles usually read "Artist A, Artist B - Song (Official Video)". Pick the part that
     * names the song, but only discard a side that actually mentions the wanted artist.
     */
    private fun recordingTitle(wantedTitle: String, candidateTitle: String, wantedArtist: String): String {
        val wanted = canonicalTitle(wantedTitle)
        fun fits(value: String) = titleScore(wanted, canonicalTitle(value)) >= MATCH_OK
        if (fits(candidateTitle)) return candidateTitle
        if (wantedArtist.isBlank()) return candidateTitle
        val clean = candidateTitle.substringBefore(" | ")
        val parts = clean.split(DASHES)
        if (parts.size >= 2) {
            val head = parts.first()
            val tail = parts.drop(1).joinToString(" - ")
            if (tokenContainment(wantedArtist, head) >= ARTIST_OK) {
                if (fits(tail)) return tail
                val stripped = withoutArtist(tail, wantedArtist)
                if (fits(stripped)) return stripped
            }
            if (tokenContainment(wantedArtist, tail) >= ARTIST_OK && fits(head)) return head
        }
        return withoutArtist(candidateTitle, wantedArtist)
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
            if (words.windowed(2).any { it == listOf("en", "vivo") || it == listOf("en", "directo") }) add("live")
        }
    }

    const val MATCH_OK = 0.85
    const val DURATION_TOLERANCE_SECONDS = 20L
    private const val ARTIST_OK = 0.8
    private const val OFFICIAL_TOLERANCE_SECONDS = 75
    private const val BACKUP_TOLERANCE_SECONDS = 90
    private const val MIN_FULL_SONG_SECONDS = 60
    private val PRIMARY_CREDIT = Regex("\\s*(?:,|;|\\s&\\s|\\s(?:feat\\.?|ft\\.?|featuring)\\s)\\s*", RegexOption.IGNORE_CASE)
    // Android's regex engine needs closing brackets escaped as well.
    private val BRACKETS = Regex("[\\(\\[\\{]([^\\(\\)\\[\\]\\{\\}]*)[\\)\\]\\}]")
    private val TRAILING_FEAT = Regex("\\s(?:feat\\.?|ft\\.|featuring)\\s[^\\(\\[\\-]*", RegexOption.IGNORE_CASE)
    private val DASHES = Regex("\\s+[-–—]\\s+")
    private val FEAT_WORDS = setOf("feat", "ft", "featuring", "con", "with", "prod")
    private val DECORATION_WORDS = setOf(
        "official", "oficial", "video", "videoclip", "audio", "lyrics", "lyric", "letra",
        "visualizer", "remastered", "remaster", "remasterizado", "soundtrack", "bso",
        "hd", "hq", "4k", "mv", "explicit", "clip",
    )
    private val VERSION_WORDS = mapOf(
        "cover" to "cover", "karaoke" to "karaoke", "instrumental" to "instrumental",
        "remix" to "remix", "live" to "live", "acoustic" to "acoustic", "acustico" to "acoustic",
        "slowed" to "slowed", "sped" to "sped", "nightcore" to "nightcore",
    )
    private val IMITATION_WORDS = setOf(
        "karaoke", "cover", "covers", "tribute", "tributo", "reaccion", "reaction", "tutorial",
    )
    private val NOISE_WORDS = setOf(
        "official", "oficial", "video", "audio", "lyrics", "lyric", "letra", "letras",
        "videoclip", "visualizer", "remastered", "remaster", "hd", "hq", "4k", "mv",
        "subtitulado", "topic", "vevo",
    )
}
