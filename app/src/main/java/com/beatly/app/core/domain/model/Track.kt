package com.beatly.app.core.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class TrackSource {
    AUDIUS,
    INVIDIOUS,
    DEEZER,
    ARCHIVE,
    JAMENDO,
    CCMIXTER,
    PIXABAY,
    UPPBEAT,
    BANDCAMP,
    JIOSAAVN;

    val badge: String
        get() = when (this) {
            AUDIUS -> "AU"
            INVIDIOUS -> "YT"
            DEEZER -> "DZ"
            ARCHIVE -> "IA"
            JAMENDO -> "JM"
            CCMIXTER -> "CC"
            PIXABAY -> "PX"
            UPPBEAT -> "UP"
            BANDCAMP -> "BC"
            JIOSAAVN -> "JS"
        }

    /** ARGB color used by the source badge in the UI. */
    val badgeColor: Int
        get() = when (this) {
            AUDIUS -> 0xFF1E88E5.toInt()
            INVIDIOUS -> 0xFFE53935.toInt()
            DEEZER -> 0xFF8E24AA.toInt()
            ARCHIVE -> 0xFF546E7A.toInt()
            JAMENDO -> 0xFFD81B60.toInt()
            CCMIXTER -> 0xFF6D4C41.toInt()
            PIXABAY -> 0xFF3949AB.toInt()
            UPPBEAT -> 0xFF00ACC1.toInt()
            BANDCAMP -> 0xFF00897B.toInt()
            JIOSAAVN -> 0xFF558B2F.toInt()
        }

    val displayName: String
        get() = when (this) {
            AUDIUS -> "Audius"
            INVIDIOUS -> "YouTube"
            DEEZER -> "Deezer"
            ARCHIVE -> "Internet Archive"
            JAMENDO -> "Jamendo"
            CCMIXTER -> "ccMixter"
            PIXABAY -> "Pixabay"
            UPPBEAT -> "Uppbeat"
            BANDCAMP -> "Bandcamp"
            JIOSAAVN -> "JioSaavn"
        }

    /** Sources that serve playable full-length audio directly. Deezer/Bandcamp need resolving. */
    val providesFullAudio: Boolean
        get() = when (this) {
            AUDIUS, INVIDIOUS, ARCHIVE, JAMENDO, CCMIXTER, PIXABAY, UPPBEAT, JIOSAAVN -> true
            DEEZER, BANDCAMP -> false
        }

    /**
     * Lower is better. Used for search ordering and de-duplication. Deezer ranks first because its
     * metadata (official title, artist, `cover_xl`) is the cleanest; the audio is upgraded to a
     * full-length stream on play. Invidious ranks behind Audius because its titles are noisier.
     */
    val searchPriority: Int
        get() = when (this) {
            DEEZER -> 0
            AUDIUS -> 1
            INVIDIOUS -> 2
            ARCHIVE -> 3
            JAMENDO -> 4
            CCMIXTER -> 5
            PIXABAY -> 6
            UPPBEAT -> 7
            BANDCAMP -> 8
            JIOSAAVN -> 9
        }
}

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val audioUrl: String,
    val source: TrackSource,
    val artworkUrl: String? = null,
    val durationSeconds: Int? = null,
    val localUri: String? = null,
    val album: String? = null,
    val popularity: Long? = null,
    val previewOnly: Boolean = false,
    /** Catalogue (Deezer) ids, when known. Used for strict artist pages and recommendations. */
    val artistId: String? = null,
    val albumId: String? = null,
    val creditedArtistIds: Set<String> = emptySet(),
) {
    val coverUrl: String? get() = artworkUrl
}
