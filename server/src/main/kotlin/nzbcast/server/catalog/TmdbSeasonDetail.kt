package nzbcast.server.catalog

import kotlinx.serialization.Serializable

@Serializable
data class TmdbSeasonDetail(val episodes: List<TmdbEpisode> = emptyList())
