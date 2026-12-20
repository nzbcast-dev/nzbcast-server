package nzbcast.server

import io.github.carterhudson.usenet.NntpServer
import io.github.carterhudson.usenet.UsenetClient
import io.github.carterhudson.usenet.ktor.StreamRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import nzbcast.server.catalog.CatalogService
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.MyListStore
import nzbcast.server.library.ProgressStore
import nzbcast.server.library.SeriesReleaseGroupStore
import nzbcast.server.library.UnavailableStore
import nzbcast.server.playback.MediaProbe
import nzbcast.server.playback.PlaybackService
import nzbcast.server.sources.Language
import nzbcast.server.sources.LanguagePreferences
import nzbcast.server.sources.fakeEngine
import nzbcast.server.sources.fakeSourceService
import nzbcast.server.sources.newznabResults
import nzbcast.server.sources.testDatabase
import nzbcast.shared.MediaType
import nzbcast.shared.PlayTarget
import nzbcast.shared.ProgressReport
import nzbcast.shared.TitleSummary
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerCorePrewarmTest {
    private val show = TitleSummary(
        tmdbId = 42,
        type = MediaType.SHOW,
        name = "Show",
        year = 2024,
        posterUrl = null,
    )

    private val showJson = """
        {"id":42,"name":"Show","original_language":"en","genres":[],
         "external_ids":{"tvdb_id":99},
         "seasons":[
           {"season_number":1,"name":"Season 1","episode_count":2},
           {"season_number":2,"name":"Season 2","episode_count":2}
         ]}
    """.trimIndent()

    private fun coreWithRecordedSearches(
        prewarmNextEpisode: Boolean,
        scope: CoroutineScope,
    ): Pair<ServerCore, List<Pair<String?, String?>>> {
        val database = testDatabase()
        val seriesReleaseGroups = SeriesReleaseGroupStore(database)
        val progress = ProgressStore(database)
        val myList = MyListStore(database)
        val unavailable = UnavailableStore(database)
        val searchedEpisodes = CopyOnWriteArrayList<Pair<String?, String?>>()
        val sources = fakeSourceService(
            failedReleases = FailedReleaseStore(database),
            seriesReleaseGroups = seriesReleaseGroups,
        ) { url ->
            when {
                url.encodedPath == "/api" -> {
                    searchedEpisodes += url.parameters["season"] to url.parameters["ep"]
                    newznabResults("Show.S01E02.1080p.WEB-TeamAlpha")
                }
                url.encodedPath == "/3/tv/42" -> showJson
                else -> null
            }
        }
        val tmdb = TmdbClient(
            TmdbClient.httpClient(
                readToken = "token",
                engine = fakeEngine { url ->
                    if (url.encodedPath == "/3/tv/42") showJson else null
                },
            ),
        )
        val streams = StreamRegistry()
        val core = ServerCore(
            catalog = CatalogService(
                tmdb = tmdb,
                omdb = null,
                progress = progress,
                myList = myList,
                unavailable = unavailable,
            ),
            progress = progress,
            myList = myList,
            playback = PlaybackService(
                sources = sources,
                languages = LanguagePreferences(
                    audio = null,
                    subtitles = Language.ENGLISH,
                    subtitlesAlways = false,
                ),
                usenet = UsenetClient(
                    NntpServer(
                        host = "127.0.0.1",
                        port = 9,
                        tls = false,
                        connections = 1,
                    ),
                ),
                streams = streams,
                streamBaseUrl = "http://127.0.0.1:8700",
                usenetServers = 1,
                unavailable = unavailable,
            ),
            sources = sources,
            seriesReleaseGroups = seriesReleaseGroups,
            streams = streams,
            mediaProbe = MediaProbe(
                streams = streams,
                streamBaseUrl = "http://127.0.0.1:8700",
            ),
            access = Access(
                password = null,
                secret = ByteArray(32),
            ),
            prewarmNextEpisode = prewarmNextEpisode,
            backgroundScope = scope,
        )
        return core to searchedEpisodes
    }

    @Test
    fun `nearing the end of an episode pre-warms the next episode once and rolls across seasons`() = runTest {
        val prewarmJob = SupervisorJob()
        val (core, searched) = coreWithRecordedSearches(
            prewarmNextEpisode = true,
            scope = CoroutineScope(coroutineContext + prewarmJob),
        )
        try {
            // Below 85%: nothing warmed.
            core.recordProgress(
                ProgressReport(
                    title = show,
                    target = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 1),
                    positionSeconds = 800.0,
                    durationSeconds = 1_000.0,
                ),
            )
            prewarmJob.children.toList().forEach { it.join() }
            assertEquals(emptyList(), searched)

            // Crossing 85% warms S1E2 once; another tick at 95% does not search again.
            core.recordProgress(
                ProgressReport(
                    title = show,
                    target = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 1),
                    positionSeconds = 860.0,
                    durationSeconds = 1_000.0,
                ),
            )
            core.recordProgress(
                ProgressReport(
                    title = show,
                    target = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 1),
                    positionSeconds = 950.0,
                    durationSeconds = 1_000.0,
                ),
            )
            prewarmJob.children.toList().forEach { it.join() }
            assertEquals(
                expected = listOf("1" to "2"),
                actual = searched,
            )

            // Season 1 finale warms S2E1.
            core.recordProgress(
                ProgressReport(
                    title = show,
                    target = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 2),
                    positionSeconds = 900.0,
                    durationSeconds = 1_000.0,
                ),
            )
            prewarmJob.children.toList().forEach { it.join() }
            assertEquals(
                expected = listOf("1" to "2", "2" to "1"),
                actual = searched,
            )
        } finally {
            prewarmJob.cancel()
        }
    }

    @Test
    fun `pre-warming does nothing when disabled in settings`() = runTest {
        val prewarmJob = SupervisorJob()
        val (core, searched) = coreWithRecordedSearches(
            prewarmNextEpisode = false,
            scope = CoroutineScope(coroutineContext + prewarmJob),
        )
        try {
            core.recordProgress(
                ProgressReport(
                    title = show,
                    target = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 1),
                    positionSeconds = 950.0,
                    durationSeconds = 1_000.0,
                ),
            )
            prewarmJob.children.toList().forEach { it.join() }

            assertEquals(emptyList(), searched)
        } finally {
            prewarmJob.cancel()
        }
    }
}
