package nzbcast.server

import io.github.carterhudson.usenet.ktor.StreamRegistry
import nzbcast.api.NzbCore
import nzbcast.api.Outcome
import nzbcast.api.ProbedMedia
import nzbcast.shared.PlayTarget
import nzbcast.api.TrackChoice
import nzbcast.server.catalog.CatalogService
import nzbcast.server.library.MyListStore
import nzbcast.server.library.ProgressStore
import nzbcast.server.library.SeriesReleaseGroupStore
import nzbcast.server.playback.MediaProbe
import nzbcast.server.playback.PlaybackService
import nzbcast.server.sources.SourceService
import nzbcast.server.sources.parseReleaseGroup
import nzbcast.shared.EpisodeSummary
import nzbcast.shared.MediaType
import nzbcast.shared.PlayRequest
import nzbcast.shared.PlayResult
import nzbcast.shared.ProgressReport
import nzbcast.shared.SeriesWatchedChange
import nzbcast.shared.TitleDetail
import nzbcast.shared.TitleSummary
import nzbcast.shared.WatchedChange

/** The server's services as a frontend sees them. */
class ServerCore(
    private val catalog: CatalogService,
    private val progress: ProgressStore,
    private val myList: MyListStore,
    private val playback: PlaybackService,
    private val sources: SourceService,
    private val seriesReleaseGroups: SeriesReleaseGroupStore,
    private val streams: StreamRegistry,
    private val mediaProbe: MediaProbe,
    private val access: Access,
) : NzbCore {
    override suspend fun signIn(password: String): String? = access.signIn(password)

    override fun isSignedIn(token: String?): Boolean = access.isSignedIn(token)

    override suspend fun trending(type: MediaType): Outcome<List<TitleSummary>> = catalog.trending(type)

    override suspend fun search(query: String): Outcome<List<TitleSummary>> = catalog.search(query)

    override suspend fun detail(
        type: MediaType,
        tmdbId: Int,
    ): Outcome<TitleDetail> = catalog.detail(
        type = type,
        tmdbId = tmdbId,
    )

    override suspend fun episodes(
        tmdbId: Int,
        season: Int,
    ): Outcome<List<EpisodeSummary>> = catalog.episodes(
        showId = tmdbId,
        season = season,
    )

    override suspend fun continueWatching(): List<TitleSummary> = progress.continueWatching()

    override suspend fun recordProgress(report: ProgressReport) {
        val finished = progress.record(report)
        if (!finished) return
        val episode = report.target as? PlayTarget.Episode ?: return
        val sourceId = report.sourceId ?: return
        val releaseName = sources.item(sourceId)?.title ?: return
        val group = parseReleaseGroup(releaseName) ?: return
        seriesReleaseGroups.remember(
            tmdbId = episode.tmdbId,
            releaseGroup = group,
        )
    }

    override suspend fun setWatched(change: WatchedChange) = progress.setWatched(change)

    override suspend fun setSeriesWatched(change: SeriesWatchedChange): Outcome<Unit> = catalog.setSeriesWatched(change)

    override suspend fun hideFromContinueWatching(
        type: MediaType,
        tmdbId: Int,
    ) = progress.hideFromContinueWatching(
        type = type,
        tmdbId = tmdbId,
    )

    override suspend fun myList(): List<TitleSummary> = myList.all()

    override suspend fun addToMyList(title: TitleSummary) = myList.add(title)

    override suspend fun removeFromMyList(
        type: MediaType,
        tmdbId: Int,
    ) = myList.remove(
        type = type,
        tmdbId = tmdbId,
    )

    override suspend fun play(request: PlayRequest): PlayResult = playback.play(request)

    override fun isStreaming(streamId: String): Boolean = streams.get(streamId) != null

    override suspend fun probe(streamId: String): ProbedMedia? = mediaProbe.media(streamId)

    override suspend fun chooseTracks(
        target: PlayTarget,
        media: ProbedMedia,
    ): TrackChoice? = playback.chooseTracks(
        target = target,
        media = media,
    )

    override fun streamPath(streamId: String): String = "/stream/$streamId"
}
