package nzbcast.server.sources

import nzbcast.server.catalog.TmdbDetail
import nzbcast.server.catalog.TmdbSeason
import nzbcast.server.catalog.TmdbEpisodeGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnimeEpisodesTest {
    private fun names(title: String) = namesEpisode(
        title = title,
        showName = "Long Series",
        season = 21,
        episode = 208,
        absolute = 1100,
    )

    // One TMDB season of 63 episodes, split as releases are into 24 and then 13.
    private val seasons = TmdbEpisodeGroup(
        id = "g",
        name = "Seasons",
        type = 6,
        groups = listOf(1 to 1..24, 2 to 25..37).map { [order, episodes] ->
            TmdbEpisodeGroup.Season(
                order = order,
                episodes = episodes.mapIndexed { position, episode ->
                    TmdbEpisodeGroup.Episode(
                        order = position,
                        seasonNumber = 1,
                        episodeNumber = episode,
                    )
                },
            )
        },
    )

    @Test
    fun `an episode TMDB keeps in one long season gets the season releases use`() {
        assertEquals(2 to 1, seasons.releaseNumber(season = 1, episode = 25))
        assertEquals(2 to 13, seasons.releaseNumber(season = 1, episode = 37))
        assertNull(seasons.releaseNumber(season = 1, episode = 18))
        assertNull(seasons.releaseNumber(season = 1, episode = 60))
    }

    @Test
    fun `an episode an ordering puts in Specials gets no release number`() {
        val specials = TmdbEpisodeGroup.Season(
            name = "Specials",
            order = 0,
            episodes = listOf(
                TmdbEpisodeGroup.Episode(
                    order = 0,
                    seasonNumber = 1,
                    episodeNumber = 38,
                ),
            ),
        )
        val withSpecials = seasons.copy(groups = listOf(specials) + seasons.groups)

        assertNull(withSpecials.releaseNumber(season = 1, episode = 38))
        assertEquals(2 to 1, withSpecials.releaseNumber(season = 1, episode = 25))
    }

    @Test
    fun `the release ordering is a TV group, else a production group of seasons`() {
        val arcs = seasons.copy(name = "Story Arcs", type = 5)
        val tv = seasons.copy(name = "Aired", type = 7)

        assertEquals("Seasons", listOf(arcs, seasons).releaseOrdering()?.name)
        assertEquals("Aired", listOf(seasons, tv).releaseOrdering()?.name)
        assertNull(listOf(arcs).releaseOrdering())
    }

    @Test
    fun `an absolute number that is also the season's episode number names no other season`() {
        fun namesFirstSeasonEighteen(title: String) = namesEpisode(
            title = title,
            showName = "Split Series",
            season = 1,
            episode = 18,
            absolute = 18,
        )

        assertTrue(namesFirstSeasonEighteen("Split.Series.S01E18.1080p.WEB-DL.AAC2.0.H.264.DUAL-GroupA"))
        assertTrue(namesFirstSeasonEighteen("[GroupB] Split Series - 18 (WEB 1080p x264 10-bit AAC-EAC3)"))
        assertFalse(namesFirstSeasonEighteen("Split.Series.S02E18.Episode.Title.1080p.WEB-DL.AAC2.0.H.264-GroupC"))
        assertFalse(namesFirstSeasonEighteen("[GroupD] Split Series: Arc Two - 05 (S02E18) (Japanese 1080p)"))
    }

    @Test
    fun `matches the absolute number in any season or after a dash`() {
        assertTrue(names("Long.Series.S22E1100.1080p.WEB-DL.Dual.Audio.AAC2.0.H.264-GroupC"))
        assertTrue(names("Long.Series.S14E1100.720p.WEB.H264-GroupE"))
        assertTrue(names("[GroupA] Long Series - 1100 (1080p) [ABCD1234]"))
        assertTrue(names("[GroupB] Long Series-1100v2 [1080p HEVC]"))
        assertTrue(names("Long Series S21E208 1080p"))
    }

    @Test
    fun `rejects other episodes and batches`() {
        assertFalse(names("[GroupB] Long Series-1155 [1080p HEVC][21100A06]"))
        assertFalse(names("Long.Series.S21E1101.1080p"))
        assertFalse(names("Long Series 1100 1080p H.264"))
        assertFalse(names("[Group] Long Series - 1090-1100 [Batch]"))
    }

    @Test
    fun `a dash number names no other season or show`() {
        fun namesFirstSeasonTwelve(title: String) = namesEpisode(
            title = title,
            showName = "SAMPLE x SHOW",
            season = 1,
            episode = 12,
            absolute = 12,
        )

        assertTrue(namesFirstSeasonTwelve("[GroupA] Sample x Show - 12 (1080p) [ABCD1234]"))
        assertFalse(namesFirstSeasonTwelve("[GroupA] Sample x Show S2 - 12 (1080p) [ABCD1234]"))
        assertFalse(namesFirstSeasonTwelve("[Group] Sample x Show - 12 (S02E12) [1080p]"))
        assertFalse(
            namesEpisode(
                title = "[GroupA] Example Show Sequel - 105 (1080p)",
                showName = "Example Show",
                season = 5,
                episode = 1,
                absolute = 105,
            ),
        )
    }

    @Test
    fun `absolute number counts regular seasons only`() {
        val show = TmdbDetail(
            id = 1,
            seasons = listOf(
                TmdbSeason(seasonNumber = 0, name = "Specials", episodeCount = 30),
                TmdbSeason(seasonNumber = 1, name = "Season 1", episodeCount = 24),
                TmdbSeason(seasonNumber = 2, name = "Season 2", episodeCount = 23),
            ),
        )
        assertEquals(25, show.absoluteEpisode(season = 2, episode = 1))
    }
}
