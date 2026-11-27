package com.beatly.app.core.domain.model

/** A music artist as returned by the catalog (Deezer). */
data class Artist(
    val id: String,
    val name: String,
    val pictureUrl: String? = null,
    val fanCount: Long = 0L,
    val albumCount: Int = 0,
) {
    /** Cosmetic "verified" flag: well-known artists (lots of fans) get the badge, like Spotify. */
    val verified: Boolean
        get() = fanCount >= VERIFIED_FAN_THRESHOLD

    companion object {
        const val VERIFIED_FAN_THRESHOLD = 100_000L
    }
}

/** An album as returned by the catalog (Deezer). */
data class Album(
    val id: String,
    val title: String,
    val artistId: String? = null,
    val artistName: String? = null,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val releaseDate: String? = null,
)

/** A catalogue (Deezer) music genre. */
data class Genre(val id: Long, val name: String)

/** A public playlist as returned by the catalog (Deezer). */
data class CatalogPlaylist(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val ownerName: String? = null,
)

/** Formats a fan count as "1,2 M de seguidores" / "350 mil seguidores". */
fun formatFans(count: Long): String = when {
    count >= 1_000_000L -> "%.1f M de seguidores".format(count / 1_000_000.0)
    count >= 1_000L -> "%d mil seguidores".format(count / 1_000L)
    else -> "$count seguidores"
}
