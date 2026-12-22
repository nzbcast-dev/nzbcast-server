package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** The services that have a title in one region, by how they offer it. */
@Serializable
data class TmdbRegionProviders(
    val flatrate: List<TmdbProvider> = emptyList(),
    val free: List<TmdbProvider> = emptyList(),
    val ads: List<TmdbProvider> = emptyList(),
    val rent: List<TmdbProvider> = emptyList(),
    val buy: List<TmdbProvider> = emptyList(),
) {
    /** The ids of the services that stream it. */
    val streamingIds: Set<Int> get() = (flatrate + free + ads).map { it.id }.toSet()

    /** Whether any store rents or sells it. */
    val forSale: Boolean get() = rent.isNotEmpty() || buy.isNotEmpty()
}
