package nzbcast.shared

import kotlinx.serialization.Serializable

@Serializable
data class Ratings(
    /** Rotten Tomatoes' critics score (the Tomatometer). Its audience score has no API. */
    val rottenTomatoesPercent: Int?,
    val imdbRating: Double?,
    /** TMDB users' average, as a percentage. */
    val tmdbPercent: Int? = null,
)
