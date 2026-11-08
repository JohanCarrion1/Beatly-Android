package com.beatly.app.core.domain.util

import java.text.Normalizer

/**
 * Shared matching/normalization helpers for music metadata coming from different sources
 * (Deezer catalog, YouTube titles, uploader names...).
 *
 * Used both to pick the RIGHT video when upgrading a track to full audio (so a cover or an
 * unrelated video never plays under a song's name) and to deduplicate search results so the same
 * song does not appear several times as "Song", "Song (Official Video)", etc.
 *
 * La normalización usa código Kotlin puro, SIN Regex: el motor de regex de Android rechaza
 * escapes que compilan bien en otros entornos ("p{M}", "{...") y una PatternSyntaxException
 * aquí crasheaba TODA búsqueda/descarga en el teléfono aunque la app compilase perfecto.
 */
object TrackMatcher {

    /** Combined 0..1 score (title weighted 60%, artist 40%) that a candidate is the wanted song. */
    fun score(
        wantedTitle: String,
        candidateTitle: String,
        wantedArtist: String = "",
        candidateArtist: String = "",
    ): Double {
        val title = titleScore(wantedTitle, candidateTitle)
        if (title <= 0.0) return 0.0
        val artist = artistScore(wantedTitle, wantedArtist, candidateTitle, candidateArtist)
        return (title * 0.6) + (artist * 0.4)
    }

    /** True when [score] is confident enough to treat the candidate as THE wanted song. */
    fun isMatch(
        wantedTitle: String,
        candidateTitle: String,
        wantedArtist: String = "",
        candidateArtist: String = "",
    ): Boolean {
        val title = titleScore(wantedTitle, candidateTitle)
        if (title <= 0.0) return false
        if (title >= TITLE_ONLY_OK) return true
        return score(wantedTitle, candidateTitle, wantedArtist, candidateArtist) >= MATCH_OK
    }

    /** Stable key that identifies a song across sources ("Song (Official Video)" == "Song"). */
    fun dedupeKey(title: String, artist: String): String =
        normalize(title) + "|" + normalize(artist)

    /** 0..1 title match: exact/substring short-circuits, otherwise token containment. */
    fun titleScore(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.contains(y) || y.contains(x)) return 0.95
        return tokenContainment(x, y)
    }

    /**
     * Fraction of the wanted tokens covered by the candidate. Extra candidate tokens (e.g.
     * "(feat. ...)", "Remastered") never penalise the score, which is what we want for music.
     */
    fun tokenContainment(wanted: String, candidate: String): Double {
        val wantTokens = tokens(wanted)
        if (wantTokens.isEmpty()) return 0.0
        val candTokens = tokens(candidate)
        if (candTokens.isEmpty()) return 0.0
        val covered = wantTokens.count { want ->
            candTokens.any { it == want || it.contains(want) || want.contains(it) }
        }
        return covered.toDouble() / wantTokens.size
    }

    /** Small bonus when the candidate lasts about as long as the wanted track (same recording). */
    fun durationBonus(wantedSeconds: Int?, candidateSeconds: Long?): Double {
        val wanted = wantedSeconds?.takeIf { it > 0 } ?: return 0.0
        val candidate = candidateSeconds?.takeIf { it > 0 } ?: return 0.0
        return if (kotlin.math.abs(wanted - candidate) <= DURATION_TOLERANCE_SECONDS) DURATION_BONUS else 0.0
    }

    private fun artistScore(
        wantedTitle: String,
        wantedArtist: String,
        candidateTitle: String,
        candidateArtist: String,
    ): Double {
        if (wantedArtist.isBlank()) return 1.0
        // The uploader/channel name is the strongest signal; a mention inside the video title
        // counts a bit less (fan uploads often name the original artist in the title).
        val byUploader = tokenContainment(wantedArtist, candidateArtist)
        val byTitle = tokenContainment(wantedArtist, candidateTitle) * 0.9
        return maxOf(byUploader, byTitle)
    }

    /**
     * lowercase + diacríticos separados (NFD) y eliminados + grupos (...) [...] {...} fuera +
     * palabras de ruido ("Official Video", "Lyrics", "Topic", "Vevo"...) removidas. Distintivo
     * como "Live", "Remix", "Cover" o "Instrumental" se conserva a propósito: marca otra
     * grabación. Todo SIN Regex (ver comentario de clase).
     */
    fun normalize(value: String): String {
        val lowered = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .filterNot { it in COMBINING_MARKS }
        return tokenize(stripGroups(lowered))
            .filter { it !in NOISE_WORDS }
            .joinToString(" ")
    }

    /** Quita el contenido entre paréntesis/corchetes/llaves sin usar Regex. */
    private fun stripGroups(value: String): String {
        val out = StringBuilder(value.length)
        var close: Char? = null
        for (c in value) {
            val closing = close
            when {
                closing == null -> when (c) {
                    '(', '[', '{' -> close = when (c) {
                        '(' -> ')'
                        '[' -> ']'
                        else -> '}'
                    }
                    else -> out.append(c)
                }
                c == closing -> close = null
                else -> { /* dentro de un grupo: se descarta */ }
            }
        }
        if (close != null) out.append(' ')
        return out.toString()
    }

    /** Parte en tokens alfanuméricos (a-z, 0-9), también sin Regex. */
    private fun tokenize(value: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        for (c in value) {
            if ((c in 'a'..'z') || (c in '0'..'9')) {
                current.append(c)
            } else if (current.isNotEmpty()) {
                tokens.add(current.toString())
                current.setLength(0)
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        return tokens
    }

    private fun tokens(value: String): List<String> =
        normalize(value).split(' ').filter { it.length > 1 }

    /** Diacríticos combinantes del bloque latino (NFD los separa en esta zona). */
    private val COMBINING_MARKS = '\u0300'..'\u036F'

    const val MATCH_OK = 0.7
    const val TITLE_ONLY_OK = 0.85
    const val DURATION_TOLERANCE_SECONDS = 15L
    private const val DURATION_BONUS = 0.05

    private val NOISE_WORDS = setOf(
        "official", "oficial", "oficiales", "video", "audio", "lyrics", "lyric", "letra",
        "videoclip", "visualizer", "remastered", "remaster", "hd", "hq", "4k", "mv",
        "sub", "espanol", "subtitulado", "topic", "vevo", "testo",
    )
}
