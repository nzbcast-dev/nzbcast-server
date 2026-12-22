package nzbcast.server.playback

import kotlinx.coroutines.test.runTest
import nzbcast.server.catalog.Region
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.catalog.TrendingSource
import nzbcast.server.catalog.TrendingTitles
import nzbcast.server.library.PlayabilityStore
import nzbcast.server.sources.fakeEngine
import nzbcast.server.sources.testDatabase
import nzbcast.shared.MediaType
import nzbcast.shared.PlayTarget
import nzbcast.shared.TrendingList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days

class PlayabilityCheckTest {
    private var now = 1.days.inWholeMilliseconds
    private val database = testDatabase()
    private val store = PlayabilityStore(
        database = database,
        clock = { now },
    )

    /** Five pages of 20 titles, all on a major service; shows last aired season 2 episode 3. */
    private val tmdb = TmdbClient(
        TmdbClient.httpClient(
            readToken = "token",
            engine = fakeEngine { url ->
                when {
                    url.encodedPath.startsWith("/3/trending/") -> {
                        val first = (url.parameters["page"]!!.toInt() - 1) * 20 + 1
                        val results = (first until first + 20).joinToString(",") { """{"id":$it,"name":"Title $it"}""" }
                        """{"results":[$results]}"""
                    }
                    url.encodedPath.endsWith("/watch/providers") ->
                        """{"results":{"US":{"flatrate":[{"provider_id":8}]}}}"""
                    else -> """{"id":1,"last_episode_to_air":{"season_number":2,"episode_number":3}}"""
                }
            },
        ),
    )
    private val trending = TrendingTitles(
        tmdb = tmdb,
        region = Region.DEFAULT,
        sources = TrendingSource.ALL,
        hidden = store::hidden,
    )
    private val tested = mutableListOf<PlayTarget>()

    private suspend fun checkAll(
        list: TrendingList,
        answer: (PlayTarget) -> Playability,
    ) {
        tested.clear()
        PlayabilityCheck(
            trending = trending,
            tmdb = tmdb,
            store = store,
            check = { target ->
                tested += target
                answer(target)
            },
        ).checkAll(list)
    }

    private suspend fun shown(list: TrendingList) = trending.titles(list).map { it.tmdbId }

    private fun failing(vararg ids: Int): (PlayTarget) -> Playability = { target ->
        if ((target as PlayTarget.Movie).tmdbId in ids) Playability.NOTHING_PLAYS else Playability.PLAYS
    }

    @Test
    fun `titles that do not play give way to the next ones, which are tested too`() = runTest {
        checkAll(TrendingList.MOVIES, failing(1, 5, 21))

        assertEquals(
            expected = (1..23).toList() - setOf(1, 5, 21),
            actual = shown(TrendingList.MOVIES),
        )
        assertEquals<List<PlayTarget>>(
            expected = (1..23).map { PlayTarget.Movie(it) },
            actual = tested,
        )
    }

    @Test
    fun `failures are tested again after a day and playing titles after a week`() = runTest {
        checkAll(TrendingList.MOVIES, failing(1))

        now += 1.days.inWholeMilliseconds
        checkAll(TrendingList.MOVIES, failing())
        assertEquals(listOf<PlayTarget>(PlayTarget.Movie(1)), tested)
        assertEquals((1..20).toList(), shown(TrendingList.MOVIES))

        now += 6.days.inWholeMilliseconds
        checkAll(TrendingList.MOVIES, failing())
        assertEquals<List<PlayTarget>>((2..20).map { PlayTarget.Movie(it) }, tested)
    }

    @Test
    fun `an unreachable service neither hides a title nor brings one back`() = runTest {
        checkAll(TrendingList.MOVIES, failing(1))
        now += 7.days.inWholeMilliseconds
        checkAll(TrendingList.MOVIES) { Playability.UNKNOWN }

        assertEquals((2..21).toList(), shown(TrendingList.MOVIES))
    }

    @Test
    fun `a show plays when its latest episode or its first does`() = runTest {
        checkAll(TrendingList.SHOWS) { target ->
            val episode = target as PlayTarget.Episode
            when {
                episode.tmdbId == 1 -> Playability.NOTHING_PLAYS
                episode.tmdbId == 2 && episode.season == 2 -> Playability.NOTHING_PLAYS
                else -> Playability.PLAYS
            }
        }

        assertEquals(
            expected = (2..21).toList(),
            actual = shown(TrendingList.SHOWS),
        )
        assertEquals(
            expected = listOf(2 to 3, 1 to 1),
            actual = tested.filterIsInstance<PlayTarget.Episode>()
                .filter { it.tmdbId == 2 }
                .map { it.season to it.episode },
        )
    }

    @Test
    fun `new settings give failures another chance`() = runTest {
        checkAll(TrendingList.MOVIES, failing(1))

        val afterSettings = PlayabilityStore(
            database = database,
            forgetBefore = now,
            clock = { now },
        )
        assertEquals(emptySet(), afterSettings.hidden(MediaType.MOVIE))
        assertEquals((2..21).toSet(), afterSettings.recentlyChecked(MediaType.MOVIE))
    }
}
