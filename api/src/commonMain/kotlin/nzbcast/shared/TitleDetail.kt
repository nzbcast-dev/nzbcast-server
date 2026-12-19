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
    /** "More like this": TMDB's recommendations for the title. */
    val similar: List<TitleSummary> = emptyList(),
)
