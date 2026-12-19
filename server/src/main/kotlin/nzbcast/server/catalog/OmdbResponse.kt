package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import nzbcast.shared.Ratings

@Serializable
data class OmdbResponse(
    @SerialName("Ratings") val ratings: List<OmdbRating> = emptyList(),
    val imdbRating: String? = null,
)

internal fun OmdbResponse.toRatings() = Ratings(
    rottenTomatoesPercent = ratings.firstOrNull { it.source == "Rotten Tomatoes" }
        ?.value?.removeSuffix("%")?.toIntOrNull(),
    imdbRating = imdbRating?.toDoubleOrNull(), // "N/A" when unrated
)
