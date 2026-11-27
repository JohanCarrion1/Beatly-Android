package com.beatly.app.core.recommendation

/** The artists the catalogue considers similar to [artistId], closest first. */
data class Neighbourhood(val artistId: String, val weight: Double, val related: List<String>)

/**
 * Similarity between artists, built from the catalogue's "related artists" lists. Close neighbours
 * count most, and an artist reached through several neighbours rises, the same idea as "listeners
 * of these artists also play...".
 */
object ArtistGraph {

    /**
     * Similarity (0..1) of every artist around [direct] (what is being listened to). [indirect]
     * holds the neighbourhoods of some of those neighbours.
     */
    fun similarities(direct: List<Neighbourhood>, indirect: List<Neighbourhood>): Map<String, Double> {
        val near = HashMap<String, Double>()
        for (station in direct) {
            station.related.forEachIndexed { index, id ->
                near.merge(id, station.weight * closeness(index, station.related.size), Double::plus)
            }
        }
        val total = HashMap(near)
        for (neighbour in indirect) {
            val strength = near[neighbour.artistId] ?: continue
            neighbour.related.forEachIndexed { index, id ->
                val gain = SECOND_STEP * strength * closeness(index, neighbour.related.size)
                total.merge(id, gain, Double::plus)
            }
        }
        val stations = direct.map { it.artistId }.toSet()
        val strongest = total.filterKeys { it !in stations }.values.maxOrNull() ?: 0.0
        val result = HashMap<String, Double>()
        if (strongest > 0) total.forEach { (id, value) -> result[id] = (value / strongest).coerceAtMost(1.0) }
        direct.forEach { result[it.artistId] = 1.0 }
        return result
    }

    private fun closeness(index: Int, size: Int): Double = 1.0 - FALLOFF * index / size.coerceAtLeast(1)

    private const val FALLOFF = 0.6
    private const val SECOND_STEP = 0.35
}
