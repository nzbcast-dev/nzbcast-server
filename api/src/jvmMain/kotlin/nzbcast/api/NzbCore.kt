package nzbcast.api

import nzbcast.shared.AnimeFilter
import nzbcast.shared.EpisodeSummary
import nzbcast.shared.Genre
import nzbcast.shared.MediaType
import nzbcast.shared.PlayRequest
import nzbcast.shared.PlayResult
import nzbcast.shared.PlayTarget
import nzbcast.shared.ProgressReport
import nzbcast.shared.SeriesWatchedChange
import nzbcast.shared.TitleDetail
import nzbcast.shared.TitleList
import nzbcast.shared.TitleOrder
import nzbcast.shared.TitleSummary
import nzbcast.shared.TrendingList
import nzbcast.shared.WatchedChange

/** One page of TMDB's. */
const val DEFAULT_TITLE_COUNT = 20

/**
 * What the server does for a frontend: titles from TMDB, the viewer's progress and My List, and playing a title
 * from Usenet. Calls to TMDB return [Outcome.Unavailable] when it cannot be reached.
 */
interface NzbCore {
    /** This week's trending titles in [list]. */
    suspend fun trending(list: TrendingList): Outcome<List<TitleSummary>>

    /** TMDB genres for [type], or the combined movie and TV genre list when null. */
    suspend fun genres(type: MediaType? = null): Outcome<List<Genre>>

    /** Movies or shows matching every TMDB genre id in [genreIds]: the first [count], or a few more, in [order]. */
    suspend fun byGenres(
        type: MediaType,
        genreIds: List<Int>,
        anime: AnimeFilter = AnimeFilter.INCLUDED,
        order: TitleOrder = TitleOrder(),
        count: Int = DEFAULT_TITLE_COUNT,
    ): Outcome<TitleList>

    /**
     * Titles matching [query] and every TMDB genre id in [genreIds], best match first: the first [count], or a few
     * more. Movies and shows both when [type] is null.
     */
    suspend fun search(
        query: String,
        type: MediaType? = null,
        genreIds: List<Int> = emptyList(),
        count: Int = DEFAULT_TITLE_COUNT,
    ): Outcome<TitleList>

    /** A title with its seasons, recommendations, ratings, resume point and marks. */
    suspend fun detail(
        type: MediaType,
        tmdbId: Int,
    ): Outcome<TitleDetail>

    /** A season's episodes, with how much of each the viewer has watched. */
    suspend fun episodes(
        tmdbId: Int,
        season: Int,
    ): Outcome<List<EpisodeSummary>>

    /** The titles the viewer has started, most recent first. */
    suspend fun continueWatching(): List<TitleSummary>

    suspend fun recordProgress(report: ProgressReport)

    /** Marks a movie or an episode watched, or unwatched. */
    suspend fun setWatched(change: WatchedChange)

    /** Marks a season, or a whole show, watched or unwatched. */
    suspend fun setSeriesWatched(change: SeriesWatchedChange): Outcome<Unit>

    /** Hides a title from [continueWatching] until it is played again. */
    suspend fun hideFromContinueWatching(
        type: MediaType,
        tmdbId: Int,
    )

    suspend fun myList(): List<TitleSummary>

    suspend fun addToMyList(title: TitleSummary)

    suspend fun removeFromMyList(
        type: MediaType,
        tmdbId: Int,
    )

    /** Picks a release for the request's title and starts streaming it, racing several at once. */
    suspend fun play(request: PlayRequest): PlayResult

    /** Whether the stream [play] handed out under [streamId] is still registered. */
    fun isStreaming(streamId: String): Boolean

    /** The tracks and length of a stream, read with ffprobe once per stream; null when it holds no video. */
    suspend fun probe(streamId: String): ProbedMedia?

    /**
     * The audio and subtitle tracks to start [media] on, by the language settings and [target]'s original language;
     * null when the release lacks them, so another release should be tried.
     */
    suspend fun chooseTracks(
        target: PlayTarget,
        media: ProbedMedia,
    ): TrackChoice?

    /** The server path that serves the stream with HTTP ranges, such as /stream/{id}. */
    fun streamPath(streamId: String): String

    /**
     * A token for an app that gave the server's password, to send with later requests; null when the password is
     * wrong, after a pause that slows guessing, and while no password is set yet. Streams need no token: their paths
     * are unguessable.
     */
    suspend fun signIn(password: String): String?

    /** True when [token] came from [signIn] with the current password; never while no password is set. */
    fun isSignedIn(token: String?): Boolean
}
