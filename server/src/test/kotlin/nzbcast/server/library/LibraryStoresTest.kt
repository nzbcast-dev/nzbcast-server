package nzbcast.server.library

import kotlinx.coroutines.test.runTest
import nzbcast.shared.MediaType
import nzbcast.shared.PlayTarget
import nzbcast.shared.ProgressReport
import nzbcast.shared.ResumePoint
import nzbcast.shared.SeasonSummary
import nzbcast.shared.TitleSummary
import nzbcast.shared.WatchedChange
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryStoresTest {
    private val show = TitleSummary(
        tmdbId = 7,
        type = MediaType.SHOW,
        name = "Sample Series",
        year = 2023,
        posterUrl = null,
    )
    private val seasons = listOf(
        SeasonSummary(number = 1, name = "Season 1", episodeCount = 2),
        SeasonSummary(number = 2, name = "Season 2", episodeCount = 10),
    )
    private val database = LibraryDatabase.open(createTempDirectory().resolve("library.db"))
    private val library = ProgressStore(database)
    private val myList = MyListStore(database)

    private suspend fun watch(
        season: Int,
        episode: Int,
        positionSeconds: Double,
    ) = library.record(
        ProgressReport(
            title = show,
            target = PlayTarget.Episode(tmdbId = 7, season = season, episode = episode),
            positionSeconds = positionSeconds,
            durationSeconds = 1_000.0,
            sourceId = "release-a",
        ),
    )

    @Test
    fun `replaying an earlier episode keeps the show at the furthest watched`() = runTest {
        watch(season = 2, episode = 3, positionSeconds = 1_000.0)
        watch(season = 2, episode = 4, positionSeconds = 1_000.0)
        watch(season = 2, episode = 3, positionSeconds = 1_000.0) // played again, to the end
        watch(season = 2, episode = 2, positionSeconds = 120.0) // and an earlier one, part way

        assertEquals(
            expected = ResumePoint(PlayTarget.Episode(tmdbId = 7, season = 2, episode = 5), positionSeconds = 0.0),
            actual = library.resumePoint(MediaType.SHOW, 7, seasons),
        )
    }

    @Test
    fun `episode in progress after the furthest watched resumes`() = runTest {
        watch(season = 2, episode = 4, positionSeconds = 1_000.0)
        watch(season = 2, episode = 5, positionSeconds = 400.0)

        assertEquals(
            expected = PlayTarget.Episode(tmdbId = 7, season = 2, episode = 5),
            actual = library.resumePoint(MediaType.SHOW, 7, seasons)?.target,
        )
    }

    @Test
    fun `partly watched episode resumes from its position on its release`() = runTest {
        watch(season = 1, episode = 1, positionSeconds = 300.0)

        assertEquals(
            expected = ResumePoint(
                target = PlayTarget.Episode(tmdbId = 7, season = 1, episode = 1),
                positionSeconds = 300.0,
                durationSeconds = 1_000.0,
                sourceId = "release-a",
            ),
            actual = library.resumePoint(MediaType.SHOW, 7, seasons),
        )
        assertEquals(
            expected = mapOf(
                1 to EpisodeProgress(
                    watchedFraction = 0.3,
                    positionSeconds = 300.0,
                    lastPlayedAt = 0,
                ),
            ),
            actual = library.episodeProgress(showId = 7, season = 1).mapValues { it.value.copy(lastPlayedAt = 0) },
        )
    }

    @Test
    fun `finished season finale resumes at next season`() = runTest {
        watch(season = 1, episode = 2, positionSeconds = 950.0)

        assertEquals(
            expected = ResumePoint(PlayTarget.Episode(tmdbId = 7, season = 2, episode = 1), 0.0),
            actual = library.resumePoint(MediaType.SHOW, 7, seasons),
        )
    }

    @Test
    fun `finished last episode has nothing to resume`() = runTest {
        watch(season = 2, episode = 10, positionSeconds = 990.0)

        assertNull(library.resumePoint(MediaType.SHOW, 7, seasons))
    }

    @Test
    fun `a title was last played when any of it was`() = runTest {
        assertNull(library.lastPlayedAt(type = MediaType.SHOW, tmdbId = 7))

        val before = System.currentTimeMillis()
        watch(season = 1, episode = 1, positionSeconds = 300.0)

        val lastPlayedAt = library.lastPlayedAt(type = MediaType.SHOW, tmdbId = 7)
        assertTrue(lastPlayedAt != null && lastPlayedAt >= before)
        assertEquals(lastPlayedAt, library.episodeProgress(showId = 7, season = 1)[1]?.lastPlayedAt)
    }

    @Test
    fun `playing a watched episode again keeps it watched`() = runTest {
        watch(season = 1, episode = 1, positionSeconds = 1_000.0)
        watch(season = 1, episode = 1, positionSeconds = 60.0)
        assertEquals(mapOf(1 to 1), library.watchedEpisodeCounts(7))
    }

    @Test
    fun `My List adds and removes`() = runTest {
        myList.add(show)
        assertEquals(listOf(show), myList.all())

        myList.remove(MediaType.SHOW, 7)
        assertEquals(emptyList(), myList.all())
    }

    @Test
    fun `marking an episode watched moves continue on and unmarking forgets it`() = runTest {
        val episode = PlayTarget.Episode(tmdbId = 7, season = 1, episode = 1)
        library.setWatched(WatchedChange(title = show, target = episode, watched = true))

        assertEquals(
            expected = mapOf(
                1 to EpisodeProgress(
                    watchedFraction = 1.0,
                    positionSeconds = 0.0,
                    lastPlayedAt = 0,
                ),
            ),
            actual = library.episodeProgress(showId = 7, season = 1).mapValues { it.value.copy(lastPlayedAt = 0) },
        )
        assertEquals(
            expected = PlayTarget.Episode(tmdbId = 7, season = 1, episode = 2),
            actual = library.resumePoint(MediaType.SHOW, 7, seasons)?.target,
        )

        library.setWatched(WatchedChange(title = show, target = episode, watched = false))
        assertNull(library.resumePoint(MediaType.SHOW, 7, seasons))
    }

    @Test
    fun `marking the series watched leaves nothing to resume and hides it`() = runTest {
        watch(season = 1, episode = 1, positionSeconds = 300.0)
        library.setSeasonsWatched(title = show, seasons = seasons, watched = true)

        assertNull(library.resumePoint(MediaType.SHOW, 7, seasons))
        assertEquals(mapOf(1 to 2, 2 to 10), library.watchedEpisodeCounts(7))
        assertEquals(emptyList(), library.continueWatching())
    }

    @Test
    fun `removed title returns to Continue watching when played again`() = runTest {
        watch(season = 1, episode = 1, positionSeconds = 300.0)
        library.hideFromContinueWatching(MediaType.SHOW, 7)
        assertEquals(emptyList(), library.continueWatching())

        Thread.sleep(5) // a later timestamp than the hide
        watch(season = 1, episode = 1, positionSeconds = 400.0)
        assertEquals(listOf(show), library.continueWatching())
    }

    @Test
    fun `failed releases survive reopening`() = runTest {
        val file = createTempDirectory().resolve("library.db")
        FailedReleaseStore(LibraryDatabase.open(file)).markFailed("dead-release")

        assertEquals(
            expected = setOf("dead-release"),
            actual = FailedReleaseStore(LibraryDatabase.open(file)).all(),
        )
    }

    @Test
    fun `failures from before a settings change get another try`() = runTest {
        val file = createTempDirectory().resolve("library.db")
        FailedReleaseStore(LibraryDatabase.open(file)).markFailed("dead-release")
        Thread.sleep(5)

        assertEquals(
            expected = emptySet(),
            actual = FailedReleaseStore(
                database = LibraryDatabase.open(file),
                forgetBefore = System.currentTimeMillis(),
            ).all(),
        )
    }

    @Test
    fun `an unavailable episode stays marked until cleared, and a movie with the same id is separate`() = runTest {
        val unavailable = UnavailableStore(database)
        unavailable.mark(PlayTarget.Episode(tmdbId = 7, season = 1, episode = 2))
        unavailable.mark(PlayTarget.Episode(tmdbId = 7, season = 2, episode = 1))
        assertEquals(setOf(2), unavailable.unavailableEpisodes(showId = 7, season = 1))
        assertEquals(false, unavailable.isMovieUnavailable(7))

        unavailable.clear(PlayTarget.Episode(tmdbId = 7, season = 1, episode = 2))
        assertEquals(emptySet(), unavailable.unavailableEpisodes(showId = 7, season = 1))
        assertEquals(setOf(1), unavailable.unavailableEpisodes(showId = 7, season = 2))
    }

    @Test
    fun `progress record returns true only once the watched threshold is reached`() = runTest {
        assertFalse(watch(season = 1, episode = 1, positionSeconds = 890.0))
        assertTrue(watch(season = 1, episode = 1, positionSeconds = 900.0))
    }

    @Test
    fun `series release group survives reopening and updates to a new group`() = runTest {
        val file = createTempDirectory().resolve("library.db")
        val firstStore = SeriesReleaseGroupStore(LibraryDatabase.open(file))
        assertNull(firstStore.groupFor(tmdbId = 7))

        firstStore.remember(
            tmdbId = 7,
            releaseGroup = "groupa",
        )
        assertEquals(
            expected = "groupa",
            actual = SeriesReleaseGroupStore(LibraryDatabase.open(file)).groupFor(tmdbId = 7),
        )

        val secondStore = SeriesReleaseGroupStore(LibraryDatabase.open(file))
        secondStore.remember(
            tmdbId = 7,
            releaseGroup = "group-b",
        )
        assertEquals(
            expected = "group-b",
            actual = SeriesReleaseGroupStore(LibraryDatabase.open(file)).groupFor(tmdbId = 7),
        )
    }

    @Test
    fun `failed releases and unavailable marks expire after TTL and can be cleared`() = runTest {
        var now = 1_000_000L
        val file = createTempDirectory().resolve("library.db")
        val db = LibraryDatabase.open(file)
        val failed = FailedReleaseStore(
            database = db,
            maxAgeMillis = 10_000L,
            clock = { now },
        )
        val unavailable = UnavailableStore(
            database = db,
            maxAgeMillis = 10_000L,
            clock = { now },
        )

        failed.markFailed("dead-1")
        unavailable.mark(PlayTarget.Movie(tmdbId = 99))
        assertEquals(1L, failed.count())
        assertEquals(1L, unavailable.count())

        // Past TTL: expired automatically without clearing.
        now += 10_001L
        assertEquals(0L, failed.count())
        assertEquals(emptySet(), failed.all())
        assertEquals(0L, unavailable.count())
        assertFalse(unavailable.isMovieUnavailable(99))

        // Fresh entries are cleared immediately by clearAll().
        failed.markFailed("dead-2")
        unavailable.mark(PlayTarget.Movie(tmdbId = 100))
        assertEquals(1L, failed.count())
        assertEquals(1L, unavailable.count())

        failed.clearAll()
        unavailable.clearAll()
        assertEquals(0L, failed.count())
        assertEquals(0L, unavailable.count())
    }
}
