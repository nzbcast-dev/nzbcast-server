package nzbcast.server.playback

import io.github.carterhudson.usenet.NntpServer
import io.github.carterhudson.usenet.UsenetClient
import io.github.carterhudson.usenet.ktor.StreamRegistry
import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.UnavailableStore
import nzbcast.server.sources.Language
import nzbcast.server.sources.LanguagePreferences
import nzbcast.server.sources.fakeSourceService
import nzbcast.server.sources.newznabResults
import nzbcast.server.sources.testDatabase
import nzbcast.shared.PlayFailure
import nzbcast.shared.PlayRequest
import nzbcast.shared.PlayResult
import nzbcast.shared.PlayTarget
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals

private const val INDEXER_ERROR = """<error code="429" description="Request limit reached"/>"""

class PlaybackServiceTest {
    private val database = testDatabase()
    private val failedReleases = FailedReleaseStore(database)

    /** Plays against TMDB and one indexer answered by [answer], and a Usenet server nothing listens on. */
    private fun playback(answer: (Url) -> String?) = PlaybackService(
        sources = fakeSourceService(
            failedReleases = failedReleases,
            answer = answer,
        ),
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
        streams = StreamRegistry(),
        streamBaseUrl = "http://127.0.0.1:8700",
        usenetServers = 1,
        unavailable = UnavailableStore(database),
    )

    /** Releases whose NZB was asked for, by name. */
    private val fetched: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** TMDB and an indexer listing [releases], whose NZB links all answer with an indexer error. */
    private fun movieAnswers(
        releases: List<String> = listOf("Movie.2020.1080p.WEB"),
    ): (Url) -> String? = { url ->
        when {
            url.encodedPath == "/3/movie/1" -> """{"id":1,"original_language":"en","external_ids":{"imdb_id":"tt1"}}"""
            url.encodedPath == "/api" -> newznabResults(*releases.toTypedArray())
            url.encodedPath.startsWith("/get/") -> {
                fetched += url.encodedPath.removePrefix("/get/")
                INDEXER_ERROR
            }
            else -> null
        }
    }

    private val threeReleases = listOf("Movie.2020.1080p.WEB", "Movie.2020.1080p.BluRay", "Movie.2020.720p.WEB")

    @Test
    fun `a chosen release is the only one tried`() = runTest {
        playback(movieAnswers(releases = threeReleases)).play(
            PlayRequest(
                target = PlayTarget.Movie(1),
                sourceId = "Movie.2020.720p.WEB",
            ),
        )

        assertEquals(
            expected = setOf("Movie.2020.720p.WEB"),
            actual = fetched,
        )
    }

    @Test
    fun `releases known to be dead are not tried again`() = runTest {
        failedReleases.markFailed("Movie.2020.1080p.WEB")

        playback(movieAnswers(releases = threeReleases)).play(
            PlayRequest(
                target = PlayTarget.Movie(1),
                failedSourceId = "Movie.2020.720p.WEB",
            ),
        )

        assertEquals(
            expected = setOf("Movie.2020.1080p.BluRay"),
            actual = fetched,
        )
    }

    @Test
    fun `an indexer error in place of an NZB leaves the release eligible`() = runTest {
        val result = playback(movieAnswers()).play(PlayRequest(PlayTarget.Movie(1)))

        assertEquals(
            expected = PlayResult.Failed(PlayFailure.Unreachable("Indexer")),
            actual = result,
        )
        assertEquals(
            expected = emptySet(),
            actual = failedReleases.all(),
        )
    }

    @Test
    fun `a check says nothing plays only when no release is left`() = runTest {
        assertEquals(
            expected = Playability.NOTHING_PLAYS,
            actual = playback(movieAnswers(releases = emptyList())).check(PlayTarget.Movie(1)),
        )

        threeReleases.forEach { failedReleases.markFailed(it) }
        assertEquals(
            expected = Playability.NOTHING_PLAYS,
            actual = playback(movieAnswers(releases = threeReleases)).check(PlayTarget.Movie(1)),
        )
        assertEquals(emptySet(), fetched)
    }

    @Test
    // Not runTest, whose skipped time would run out the check's timeout at once.
    fun `a check tries three releases, and an indexer error leaves it unknown`() = runBlocking {
        val releases = threeReleases + "Movie.2020.480p.WEB"

        assertEquals(
            expected = Playability.UNKNOWN,
            actual = playback(movieAnswers(releases = releases)).check(PlayTarget.Movie(1)),
        )
        assertEquals(3, fetched.size, "Fetched $fetched")
        assertEquals(
            expected = Playability.UNKNOWN,
            actual = playback { null }.check(PlayTarget.Movie(1)),
        )
    }
}
