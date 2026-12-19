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
        showName = "One Piece",
        season = 21,
        episode = 208,
        absolute = 1100,
    )

    // Tokyo Revengers: TMDB's one season of 63, split as releases are into 24 and then 13.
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
            showName = "Tokyo Revengers",
            season = 1,
            episode = 18,
            absolute = 18,
        )

        assertTrue(namesFirstSeasonEighteen("Tokyo.Revengers.S01E18.1080p.CR.WEB-DL.AAC2.0.H.264.DUAL-BiOMA"))
        assertTrue(namesFirstSeasonEighteen("[NotYears] Tokyo Revengers - 18 (WEB 1080p x264 10-bit AAC-EAC3)"))
        assertFalse(namesFirstSeasonEighteen("Tokyo.Revengers.S02E18.A.Bad.Hunch.1080p.DSNP.WEB-DL.AAC2.0.H.264-OldT"))
        assertFalse(namesFirstSeasonEighteen("[ToonsHub] Tokyo Revengers: Tenjiku-hen - 05 (S02E18) (Japanese 1080p)"))
    }

    @Test
    fun `matches the absolute number in any season or after a dash`() {
        assertTrue(names("One.Piece.S22E1100.1080p.CR.WEB-DL.Dual.Audio.AAC2.0.H.264-OldT"))
        assertTrue(names("One.Piece.S14E1100.720p.WEB.H264-SKYANiME"))
        assertTrue(names("[SubsPlease] One Piece - 1100 (1080p) [ABCD1234]"))
        assertTrue(names("[ASW] One Piece-1100v2 [1080p HEVC]"))
        assertTrue(names("One Piece S21E208 1080p"))
    }

    @Test
    fun `rejects other episodes and batches`() {
        assertFalse(names("[ASW] One Piece-1155 [1080p HEVC][21100A06]"))
        assertFalse(names("One.Piece.S21E1101.1080p"))
        assertFalse(names("One Piece 1100 1080p H.264"))
        assertFalse(names("[Group] One Piece - 1090-1100 [Batch]"))
    }

    @Test
    fun `a dash number names no other season or show`() {
        fun namesFirstSeasonTwelve(title: String) = namesEpisode(
            title = title,
            showName = "SPY x FAMILY",
            season = 1,
            episode = 12,
            absolute = 12,
        )

        assertTrue(namesFirstSeasonTwelve("[SubsPlease] Spy x Family - 12 (1080p) [ABCD1234]"))
        assertFalse(namesFirstSeasonTwelve("[SubsPlease] Spy x Family S2 - 12 (1080p) [ABCD1234]"))
        assertFalse(namesFirstSeasonTwelve("[Group] Spy x Family - 12 (S02E12) [1080p]"))
        assertFalse(
            namesEpisode(
                title = "[SubsPlease] Naruto Shippuden - 105 (1080p)",
                showName = "Naruto",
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
