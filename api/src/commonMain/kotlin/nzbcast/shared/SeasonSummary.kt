package nzbcast.shared

import kotlinx.serialization.Serializable

@Serializable
data class SeasonSummary(
    val number: Int,
    val name: String,
    val episodeCount: Int,
    val watchedEpisodeCount: Int = 0,
)
