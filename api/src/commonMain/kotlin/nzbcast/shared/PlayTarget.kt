package nzbcast.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface PlayTarget {
    @Serializable
    @SerialName("movie")
    data class Movie(val tmdbId: Int) : PlayTarget

    @Serializable
    @SerialName("episode")
    data class Episode(
        val tmdbId: Int,
        val season: Int,
        val episode: Int,
    ) : PlayTarget
}
