package nzbcast.shared

import kotlinx.serialization.Serializable

@Serializable
data class TitleDetail(
    val summary: TitleSummary,
    val overview: String,
    val runtimeMinutes: Int?,
    val genres: List<String>,
    val backdropUrl: String?,
    /** The title's wordmark from TMDB, shown in place of its name; null when TMDB has none. */
    val logoUrl: String? = null,
    val imdbId: String?,
    val ratings: Ratings,
    val seasons: List<SeasonSummary>,
    val inMyList: Boolean = false,
    /** A movie whose every release was dead when last tried. Episodes say so in their own summaries. */
    val unavailable: Boolean = false,
    val resume: ResumePoint? = null,
    /** A finished movie, or a show with every regular-season episode watched. */
    val watched: Boolean = false,
    /** Japanese animation. */
    val anime: Boolean = false,
    /** The age rating in the US, such as PG-13 or TV-MA; null when TMDB has none. */
    val officialRating: String? = null,
    /** The network a show airs on, or the company that made a movie. */
    val studio: String? = null,
    /** When a show's latest episode aired, as yyyy-MM-dd. */
    val latestEpisodeDate: String? = null,
    /** When the viewer last played any of it, in epoch milliseconds. */
    val lastPlayedAt: Long? = null,
    /** "More like this": TMDB's recommendations for the title. */
    val similar: List<TitleSummary> = emptyList(),
)
