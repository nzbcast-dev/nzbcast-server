package nzbcast.shared

import kotlinx.serialization.Serializable

@Serializable
data class TitleSummary(
    val tmdbId: Int,
    val type: MediaType,
    val name: String,
    val year: Int?,
    val posterUrl: String?,
    /** When the movie came out or the show first aired, as yyyy-MM-dd; null on titles read back from the library. */
    val releaseDate: String? = null,
)
