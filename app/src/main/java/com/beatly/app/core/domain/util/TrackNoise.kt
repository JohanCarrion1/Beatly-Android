package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import java.text.Normalizer
import java.util.Locale

/** Versions that are almost never what somebody wants to hear: covers, karaoke, ambience, speed edits. */
object TrackNoise {

    /** Words that make a song a version/imitation, not the recording itself. */
    private val JUNK = listOf(
        "karaoke", "cover", "covers", "tribute", "tributo", "nightcore", "sped up", "speed up", "slowed",
        "8d audio", "8d", "soundscape", "soundscapes", "white noise", "rain sounds", "sleep music",
        "instrumental version", "originally performed", "made famous", "in the style of", "al estilo de",
        "type beat", "ringtone", "tono de llamada",
    )

    /** Legit but secondary: shown after the original. */
    private val SECONDARY = listOf("remix", "live", "en vivo", "acoustic", "acustico", "version", "versión", "mix")

    private fun words(value: String): String {
        val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val plain = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return plain.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ", prefix = " ", postfix = " ")
    }

    private fun hits(haystack: String, list: List<String>, except: String): Boolean =
        list.any { marker ->
            val m = words(marker)
            m in haystack && m !in except
        }

    /** True when the track is a junk version and [wanted] (what the user typed / the seed song) did not ask for it. */
    fun isJunk(track: Track, wanted: String = ""): Boolean =
        hits(words(track.title + " " + track.artist), JUNK, words(wanted))

    /** True for remixes, live takes and the like that the user did not ask for. */
    fun isSecondary(track: Track, wanted: String = ""): Boolean =
        hits(words(track.title), SECONDARY, words(wanted))
}
