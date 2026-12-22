package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** /movie/{id} or /tv/{id} with external_ids and recommendations appended. Fields a type lacks stay null or empty. */
@Serializable
data class TmdbDetail(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val overview: String = "",
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("last_episode_to_air") val lastEpisodeToAir: TmdbEpisode? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
    val seasons: List<TmdbSeason> = emptyList(),
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val recommendations: TmdbPage? = null,
    val images: TmdbImages? = null,
    val networks: List<TmdbCompany> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<TmdbCompany> = emptyList(),
    @SerialName("release_dates") val releaseDates: TmdbReleaseDates? = null,
    @SerialName("content_ratings") val contentRatings: TmdbContentRatings? = null,
) {
    /** The movie's or show's date; TMDB sends an empty one when it has none. */
    val date: String?
        get() = (releaseDate ?: firstAirDate)?.ifEmpty { null }

    /** The age rating in the US, whose ratings most titles have. */
    val officialRating: String?
        get() {
            val movie = releaseDates?.results.orEmpty()
                .filter { it.country == RATING_COUNTRY }
                .flatMap { it.releases }
                .map { it.certification }
            val show = contentRatings?.results.orEmpty()
                .filter { it.country == RATING_COUNTRY }
                .map { it.rating }

            return (movie + show).firstOrNull { it.isNotEmpty() }
        }

    val isAnime: Boolean
        get() = isAnime(
            originalLanguage = originalLanguage,
            genreIds = genres.map { it.id },
        )
}

/** Japanese animation. */
internal fun isAnime(
    originalLanguage: String?,
    genreIds: List<Int>,
): Boolean = originalLanguage == LANGUAGE_JAPANESE && ANIMATION_GENRE_ID in genreIds

internal const val LANGUAGE_JAPANESE = "ja"
private const val RATING_COUNTRY = "US"
