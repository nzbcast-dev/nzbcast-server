package nzbcast.server

import io.github.carterhudson.usenet.NntpServer
import io.github.carterhudson.usenet.UsenetClient
import io.github.carterhudson.usenet.ktor.StreamRegistry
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
import nzbcast.shared.WatchedChange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerCoreReleaseGroupTest {
    private val show = TitleSummary(
        tmdbId = 42,
        type = MediaType.SHOW,
        name = "Sample Series",
        year = 2023,
        posterUrl = null,
    )
    private val movie = TitleSummary(
        tmdbId = 42,
        type = MediaType.MOVIE,
        name = "Movie",
        year = 2023,
        posterUrl = null,
    )

    @Test
    fun `finishing an episode clamps its release group without affecting movies or manual watched marks`() = runTest {
        val database = testDatabase()
        val seriesReleaseGroups = SeriesReleaseGroupStore(database)
        val progress = ProgressStore(database)
        val myList = MyListStore(database)
        val unavailable = UnavailableStore(database)
        val showJson = """
            {"id":42,"name":"Sample Series","original_language":"ja","genres":[],
             "external_ids":{"tvdb_id":99},"seasons":[{"season_number":1,"name":"Season 1","episode_count":12}]}
        """.trimIndent()
        val movieJson = """{"id":42,"original_language":"en","external_ids":{"imdb_id":"tt42"}}"""
        val sources = fakeSourceService(
            failedReleases = FailedReleaseStore(database),
            seriesReleaseGroups = seriesReleaseGroups,
        ) { url ->
            when {
                url.encodedPath == "/api" -> newznabResults(
                    "[GroupA] Sample Series - 01 (1080p)",
                    "[Group-B] Sample Series - 02 (1080p)",
                    "Movie.2023.1080p.WEB-TeamBeta",
                )
                url.encodedPath == "/3/tv/42" -> showJson
                url.encodedPath == "/3/movie/42" -> movieJson
                else -> null
            }
        }
        val streams = StreamRegistry()
        val tmdb = TmdbClient(
            TmdbClient.httpClient(
                readToken = "token",
                engine = fakeEngine { null },
            ),
        )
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
        )

        val episodeOne = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 1)
        val episodeTwo = PlayTarget.Episode(tmdbId = 42, season = 1, episode = 2)
        val movieTarget = PlayTarget.Movie(tmdbId = 42)
        sources.sources(episodeOne)
        sources.sources(movieTarget)

        // Finishing a movie never clamps a series group.
        core.recordProgress(
            ProgressReport(
                title = movie,
                target = movieTarget,
                positionSeconds = 950.0,
                durationSeconds = 1_000.0,
                sourceId = "Movie.2023.1080p.WEB-TeamBeta",
            ),
        )
        assertNull(seriesReleaseGroups.groupFor(tmdbId = 42))

        // Partial watch does not clamp yet.
        core.recordProgress(
            ProgressReport(
                title = show,
                target = episodeOne,
                positionSeconds = 500.0,
                durationSeconds = 1_000.0,
                sourceId = "[GroupA] Sample Series - 01 (1080p)",
            ),
        )
        assertNull(seriesReleaseGroups.groupFor(tmdbId = 42))

        // Crossing 90% clamps to GroupA.
        core.recordProgress(
            ProgressReport(
                title = show,
                target = episodeOne,
                positionSeconds = 920.0,
                durationSeconds = 1_000.0,
                sourceId = "[GroupA] Sample Series - 01 (1080p)",
            ),
        )
        assertEquals(
            expected = "groupa",
            actual = seriesReleaseGroups.groupFor(tmdbId = 42),
        )

        // Manually marking watched leaves the clamped group intact.
        core.setWatched(
            WatchedChange(
                title = show,
                target = episodeTwo,
                watched = true,
            ),
        )
        assertEquals(
            expected = "groupa",
            actual = seriesReleaseGroups.groupFor(tmdbId = 42),
        )

        // Finishing a later episode from another group updates the clamped group.
        core.recordProgress(
            ProgressReport(
                title = show,
                target = episodeTwo,
                positionSeconds = 950.0,
                durationSeconds = 1_000.0,
                sourceId = "[Group-B] Sample Series - 02 (1080p)",
            ),
        )
        assertEquals(
            expected = "group-b",
            actual = seriesReleaseGroups.groupFor(tmdbId = 42),
        )
    }
}
