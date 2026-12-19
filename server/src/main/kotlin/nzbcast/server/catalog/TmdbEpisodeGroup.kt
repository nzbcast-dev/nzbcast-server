package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Another ordering of a show's episodes, such as anime TMDB keeps in one long season split into the seasons releases
 * use. [type] is TMDB's: 6 production, 7 TV, among others. [groups] come only with the group's own detail.
 */
@Serializable
data class TmdbEpisodeGroup(
    val id: String,
    val name: String,
    val type: Int,
    val groups: List<Season> = emptyList(),
) {
    @Serializable
    data class Season(
        val name: String = "",
        val order: Int,
        val episodes: List<Episode> = emptyList(),
    )

    @Serializable
    data class Episode(
        val order: Int,
        @SerialName("season_number") val seasonNumber: Int,
        @SerialName("episode_number") val episodeNumber: Int,
    )
}
