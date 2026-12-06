package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import java.text.Normalizer
import java.util.Locale

/** Decides when a search is about an artist, and which songs really belong to that artist. */
object ArtistFilter {

    /** Accent, case, spacing and punctuation independent identity of an artist name. */
    fun key(name: String): String {
        val decomposed = Normalizer.normalize(name.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return buildString {
            for (c in decomposed) if (c.isLetterOrDigit()) append(c)
        }
    }

    /** Key of a channel/uploader name without "- Topic", "VEVO" or "Oficial" suffixes. */
    private fun channelKey(name: String): String {
        var value = key(name)
        for (suffix in CHANNEL_SUFFIXES) {
            if (value.length > suffix.length) value = value.removeSuffix(suffix)
        }
        return value
    }

    /** True only when [artist] performs the song: main artist, credited artist or featuring. */
    fun belongsTo(track: Track, artist: String, artistId: String? = null): Boolean {
        if (artistId != null && track.artistId == artistId) return true
        val wanted = key(artist)
        if (wanted.isEmpty() || isImitation(track, artist)) return false
        if (key(track.artist) == wanted || channelKey(track.artist) == wanted) return true
        if (credits(track.artist).any { channelKey(it) == wanted }) return true
        if (FEATURING.findAll(track.title).any { match ->
                credits(match.groupValues[1]).any { key(it) == wanted }
            }
        ) return true
        // "Artist - Song" style video titles uploaded by labels or fan channels. Catalogue songs
        // name their performer properly, so a dash in their title proves nothing.
        if (track.artistId != null) return false
        val dash = DASH.find(track.title) ?: return false
        return credits(track.title.substring(0, dash.range.first)).any { key(it) == wanted }
    }

    /**
     * The songs of one catalogue artist among [tracks]: his own and real collaborations. Another
     * profile with the same name is usually somebody else, so it only counts for little known
     * artists, whose songs are often split across several profiles.
     */
    fun songsOf(artist: Artist, tracks: List<Track>): List<Track> {
        val wanted = key(artist.name)
        val acceptNamesakes = artist.fanCount < NAMESAKE_MAX_FANS
        return tracks.filter { track ->
            when {
                track.artistId == artist.id -> true
                !belongsTo(track, artist.name, artist.id) -> false
                track.artistId != null && key(track.artist) == wanted -> acceptNamesakes
                else -> true
            }
        }
    }

    /** Karaoke, covers and tributes mention the artist but are performed by somebody else. */
    private fun isImitation(track: Track, artist: String): Boolean {
        val wanted = words(artist)
        val found = words(track.title + " " + track.artist)
        return IMITATIONS.any { " $it " in found && " $it " !in wanted }
    }

    private fun words(value: String): String {
        val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val plain = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return plain.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ", prefix = " ", postfix = " ")
    }

    /** Names under which the catalogue may know the performer of [track], most likely first. */
    fun possibleNames(track: Track): List<String> {
        val channel = track.artist.replace(CHANNEL_DECORATION, "").trim()
        val primary = channel.split(PRIMARY_SEPARATORS).first().trim()
        val dash = DASH.find(track.title)
        val fromTitle = if (track.artistId == null && dash != null) {
            track.title.substring(0, dash.range.first).split(PRIMARY_SEPARATORS).first().trim()
        } else {
            ""
        }
        return listOf(channel, primary, fromTitle).filter { it.isNotBlank() }.distinctBy { key(it) }
    }

    /**
     * The artist the user is looking for, or null when the query is about something else (a song
     * title, "artist + song"...).
     */
    fun artistForQuery(query: String, artists: List<Artist>, tracks: List<Track>): Artist? {
        val words = query.trim().split(' ').filter { it.isNotBlank() }
        val withoutFiller = words.filter { key(it) !in FILLER_WORDS }.joinToString(" ")
        for (candidate in listOf(query, withoutFiller).distinct()) {
            val wanted = key(candidate)
            if (wanted.isEmpty()) continue
            val exact = artists.filter { key(it.name) == wanted }.maxByOrNull { it.fanCount }
            if (exact != null) {
                // An artist that shares its name with a song is not what was searched when the
                // catalogue knows that song by other performers (the smaller the artist, the fewer
                // songs it takes to prove it).
                val songs = tracks.take(SONG_EVIDENCE_WINDOW).count {
                    key(TrackMatcher.canonicalTitle(it.title)) == wanted && key(it.artist) != wanted
                }
                val isSongTitle = when {
                    songs == 0 -> false
                    exact.fanCount < SMALL_ARTIST_FANS -> true
                    songs >= 3 -> exact.fanCount < BIG_ARTIST_FANS
                    else -> exact.fanCount < MID_ARTIST_FANS
                }
                return if (isSongTitle) null else exact
            }
        }
        // Still typing the name: "corazon serr" -> "Corazón Serrano".
        val typed = key(query)
        if (typed.length < MIN_PREFIX) return null
        // ...but not when what is being typed is the start of a song title.
        if (tracks.take(SONG_EVIDENCE_WINDOW).any { key(TrackMatcher.canonicalTitle(it.title)).startsWith(typed) &&
                !key(it.artist).startsWith(typed) }
        ) return null
        return artists.filter {
            val name = key(it.name)
            name.startsWith(typed) && typed.length * 10 >= name.length * 7 && it.fanCount >= PREFIX_FANS
        }.maxByOrNull { it.fanCount }
    }

    private fun credits(value: String): List<String> =
        listOf(value) + value.split(CREDIT_SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }

    private val CREDIT_SEPARATORS = Regex(
        "\\s*(?:,|;|/|&|\\+|\\s(?:feat\\.?|ft\\.?|featuring|x|y|and|con|vs\\.?)\\s)\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val FEATURING = Regex(
        "(?:\\bfeat\\.?|\\bft\\.|\\bfeaturing)\\s+([^\\(\\)\\[\\]\\|\\-]+)",
        RegexOption.IGNORE_CASE,
    )
    private val DASH = Regex("\\s+[-–—]\\s+")
    private val CHANNEL_DECORATION = Regex(
        "(?:\\s*-\\s*topic|\\s*vevo|\\s+oficial|\\s+official)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val PRIMARY_SEPARATORS = Regex(
        "\\s*(?:,|;|&|\\s(?:feat\\.?|ft\\.?|featuring)\\s)\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val IMITATIONS = listOf(
        "karaoke", "cover", "covers", "tribute", "tributo", "originally performed", "made famous",
        "in the style of", "al estilo de", "type beat",
    )
    private const val NAMESAKE_MAX_FANS = 5_000L
    private val CHANNEL_SUFFIXES = listOf("topic", "vevo", "oficial", "official")
    private val FILLER_WORDS = setOf(
        "canciones", "cancion", "musica", "music", "songs", "de", "mix", "exitos", "grandes",
        "todas", "las", "sus", "artista",
    )
    private const val SMALL_ARTIST_FANS = 1_000L
    private const val MID_ARTIST_FANS = 150_000L
    private const val BIG_ARTIST_FANS = 1_500_000L
    private const val SONG_EVIDENCE_WINDOW = 8
    private const val PREFIX_FANS = 10_000L
    private const val MIN_PREFIX = 4
}
