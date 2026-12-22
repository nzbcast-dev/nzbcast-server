package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One /trending, /discover or /search/multi result; only multi endpoints set media_type. Movies use title and
 * release_date; shows use name and first_air_date.
 */
@Serializable
data class TmdbResult(
    val id: Int,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
) {
    /** The movie's or show's date; TMDB sends an empty one when it has none. */
    val date: String?
        get() = (releaseDate ?: firstAirDate)?.ifEmpty { null }

    val isAnime: Boolean
        get() = isAnime(
            originalLanguage = originalLanguage,
            genreIds = genreIds,
        )
}
