package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** A show's other orderings of its episodes, without their contents. */
@Serializable
data class TmdbEpisodeGroups(val results: List<TmdbEpisodeGroup> = emptyList())
