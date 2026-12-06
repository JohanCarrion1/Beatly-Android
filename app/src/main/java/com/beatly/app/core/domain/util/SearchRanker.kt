package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import java.text.Normalizer
import java.util.Locale

/**
 * Orders search results by how well they answer what was typed: the exact song first, then
 * "artist + song" combinations, then looser matches. Results that share no word with the query
 * (the catalogue loves to return "Una Noche..." for "Un año") are dropped when better ones exist.
 */
object SearchRanker {

    fun rank(query: String, tracks: List<Track>): List<Track> {
        val q = tokens(query)
        if (q.isEmpty() || tracks.isEmpty()) return tracks
        val significant = q.filter { it !in STOP }.ifEmpty { q }
        val queryKey = q.joinToString("")
        val scored = tracks.mapIndexed { index, track ->
            Scored(track, index, score(track, q, significant, queryKey, query), coverage(track, significant))
        }
        val strong = scored.count { it.coverage >= MIN_COVERAGE }
        val kept = if (strong >= MIN_KEEP) scored.filter { it.coverage >= MIN_COVERAGE } else scored
        return kept.sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.index }).map { it.track }
    }

    /**
     * Uploads of a song the catalogue already has ("Someone I Used to know - Morat ft. James TW" by a
     * fan channel) only repeat it with worse artwork and metadata: dropped when the catalogue has the
     * song and the upload adds nothing but credits and "official video" decoration. Remixes, live
     * takes and other versions stay, because they add words.
     */
    fun dropShadowedUploads(tracks: List<Track>): List<Track> {
        val catalogue = tracks.filter { it.source == TrackSource.DEEZER }
        if (catalogue.isEmpty()) return tracks
        class Known(val title: Set<String>, val artist: Set<String>)
        val known = catalogue.map { c ->
            Known(tokens(TrackMatcher.canonicalTitle(c.title)).toSet(), tokens(c.artist).toSet())
        }
        return tracks.filter { t ->
            if (t.source == TrackSource.DEEZER) return@filter true
            val words = (tokens(TrackMatcher.canonicalTitle(t.title)) + tokens(t.artist))
                .filter { it !in UPLOAD_NOISE }.toSet()
            if (words.isEmpty()) return@filter true
            known.none { c ->
                val all = c.title + c.artist
                words.containsAll(c.title) && (words - all).all { extra ->
                    // "Moratlandia" is the channel of "Morat".
                    c.artist.any { it.length >= 4 && extra.startsWith(it) }
                }
            }
        }
    }

    private data class Scored(val track: Track, val index: Int, val score: Double, val coverage: Double)

    private fun score(track: Track, q: List<String>, significant: List<String>, queryKey: String, raw: String): Double {
        val canonical = TrackMatcher.canonicalTitle(track.title)
        val titleTokens = tokens(canonical)
        val titleKey = titleTokens.joinToString("")
        val artistKey = tokens(track.artist.removeSuffix(" - Topic")).joinToString("")
        var score = 4.0 * coverage(track, significant)
        when {
            titleKey == queryKey -> score += 4.0
            (artistKey + titleKey) == queryKey || (titleKey + artistKey) == queryKey -> score += 3.5
            titleKey.startsWith(queryKey) -> score += 2.0
            queryKey.contains(titleKey) && titleKey.length >= 4 -> score += 1.5 // "artista cancion"
        }
        // Shorter, cleaner titles first: "Un Año" before "Un Año (Bachata Version)".
        val extra = titleTokens.count { it !in q }
        score -= (0.12 * extra).coerceAtMost(0.8)
        if (TrackNoise.isJunk(track, raw)) score -= 3.0
        else if (TrackNoise.isSecondary(track, raw)) score -= 0.8
        score += 0.9 * ((track.popularity ?: 0L) / 1_000_000.0).coerceIn(0.0, 1.0)
        if (track.source == TrackSource.DEEZER) score += 0.3
        return score
    }

    /** 0..1: how much of the typed words the title/artist contain (exact, typo or still-typing prefix). */
    fun coverage(track: Track, significant: List<String>): Double {
        if (significant.isEmpty()) return 0.0
        val title = tokens(track.title)
        val artist = tokens(track.artist)
        val last = significant.size - 1
        var total = 0.0
        significant.forEachIndexed { i, token ->
            total += maxOf(
                match(token, title, prefix = i == last),
                0.8 * match(token, artist, prefix = i == last),
            )
        }
        return total / significant.size
    }

    private fun match(token: String, pool: List<String>, prefix: Boolean): Double {
        var best = 0.0
        for (word in pool) {
            val value = when {
                word == token -> 1.0
                prefix && token.length >= 2 && word.startsWith(token) -> 0.8
                token.length >= 4 && word.length >= 4 && editDistance(token, word) <= if (token.length >= 8) 2 else 1 -> 0.7
                else -> 0.0
            }
            if (value > best) best = value
            if (best == 1.0) break
        }
        return best
    }

    fun tokens(value: String): List<String> {
        val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val plain = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return plain.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }
    }

    private fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 3
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(
                    previous[j] + 1,
                    current[j - 1] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
            }
            previous = current
        }
        return previous[b.length]
    }

    private val UPLOAD_NOISE = setOf(
        "official", "oficial", "video", "videoclip", "audio", "lyrics", "lyric", "letra", "visualizer",
        "hd", "hq", "4k", "mv", "topic", "vevo", "ft", "feat", "featuring", "with", "con", "ingles", "espanol",
    )
    private val STOP = setOf("de", "la", "el", "los", "las", "y", "en", "a", "the", "of", "and", "un", "una", "me", "mi", "tu", "te", "que")
    private const val MIN_COVERAGE = 0.5
    private const val MIN_KEEP = 4
}
