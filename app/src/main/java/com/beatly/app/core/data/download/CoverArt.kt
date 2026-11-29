package com.beatly.app.core.data.download

/** Qué imagen pedir como portada y qué parte de ella usar. */
object CoverArt {

    data class Square(val left: Int, val top: Int, val size: Int)

    /** Direcciones a probar, de la de mejor calidad a la que seguro existe. */
    fun candidates(trackId: String, artworkUrl: String?): List<String> {
        val result = ArrayList<String>()
        val original = artworkUrl?.trim().orEmpty().let { if (it.startsWith("//")) "https:$it" else it }
        if (original.startsWith("http")) {
            larger(original)?.let { result += it }
            result += original
        }
        if (trackId.startsWith(YOUTUBE_PREFIX)) {
            result += "https://i.ytimg.com/vi/${trackId.removePrefix(YOUTUBE_PREFIX)}/hqdefault.jpg"
        }
        return result.distinct()
    }

    /**
     * Recorte cuadrado centrado. Las miniaturas 4:3 de YouTube llevan franjas negras arriba y abajo
     * alrededor de la imagen 16:9, así que se recorta dentro de esa imagen.
     */
    fun square(url: String, width: Int, height: Int): Square {
        val letterboxed = "ytimg.com" in url && width * 3 == height * 4
        val usableHeight = if (letterboxed) width * 9 / 16 else height
        val size = minOf(width, usableHeight)
        return Square((width - size) / 2, (height - size) / 2, size)
    }

    private fun larger(url: String): String? = when {
        "ytimg.com/vi" in url -> url.substringBefore('?')
            .replace(Regex("/(hq|mq|sd)?default\\.jpg$"), "/maxresdefault.jpg")
        "googleusercontent.com" in url || "ggpht.com" in url ->
            url.replace(Regex("=w\\d+-h\\d+"), "=w800-h800")
        "dzcdn.net" in url -> url.replace(Regex("/\\d{2,3}x\\d{2,3}-"), "/1000x1000-")
        else -> null
    }?.takeIf { it != url }

    private const val YOUTUBE_PREFIX = "invidious:"
}
