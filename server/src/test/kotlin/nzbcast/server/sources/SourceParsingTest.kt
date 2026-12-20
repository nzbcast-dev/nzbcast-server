package nzbcast.server.sources

import java.time.ZonedDateTime
import kotlin.io.path.createTempFile
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class SourceParsingTest {
    private val now = ZonedDateTime.parse("2026-12-07T00:00:00Z")

    private fun item(
        guid: String,
        title: String,
        daysOld: Long = 10,
    ) = NewznabItem(
        guid = guid,
        title = title,
        link = "https://indexer/get/$guid",
        sizeBytes = 1,
        published = now.minusDays(daysOld),
    )

    @Test
    fun `ranking prefers 1080p then newest and drops discs and puts failures last`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "uhd", title = "Movie.2021.2160p.WEB-DL.x265"),
                item(guid = "hd-old", title = "Movie.2021.1080p.BluRay.x264", daysOld = 900),
                item(guid = "hd-new", title = "Movie.2021.1080p.WEB-DL.x264", daysOld = 30),
                item(guid = "disc", title = "Movie.2021.NTSC.DVD9.DD5.1"),
                item(guid = "hd-failed", title = "Movie.2021.1080p.WEB.H264", daysOld = 1),
            ),
            failedIds = setOf("hd-failed"),
            now = now,
            language = Language.ENGLISH,
            untaggedFits = true,
        )

        assertEquals(
            expected = listOf("hd-new", "hd-old", "uhd", "hd-failed"),
            actual = ranked.map { it.id },
        )
        assertEquals(
            expected = 2160,
            actual = ranked.first { it.id == "uhd" }.resolution,
        )
    }

    @Test
    fun `ranking drops dubs and puts multi language after English`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "multi", title = "Show.S01E02.MULTi.VFF.1080p.NF.WEB.H265", daysOld = 1),
                item(guid = "french", title = "Show.S01E02.FRENCH.1080p.WEB.H264", daysOld = 1),
                item(guid = "fr", title = "Show.S01E02.FR.HDTV-720p.AAC.2.0.x264-2B1C", daysOld = 1),
                item(guid = "ita-eng", title = "Show.S01E02.1080p.ITA-ENG.WEBRip.x265", daysOld = 5),
                item(guid = "english", title = "Show.S01E02.1080p.NF.WEB-DL.x264", daysOld = 300),
            ),
            failedIds = emptySet(),
            now = now,
            language = Language.ENGLISH,
            untaggedFits = true,
        )

        assertEquals(
            expected = listOf("ita-eng", "english", "multi"),
            actual = ranked.map { it.id },
        )
    }

    @Test
    fun `another language keeps its dubs first and drops others`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "untagged", title = "Show.S01E02.1080p.NF.WEB-DL.x264", daysOld = 1),
                item(guid = "multi", title = "Show.S01E02.MULTi.VFF.1080p.NF.WEB.H265", daysOld = 1),
                item(guid = "french", title = "Show.S01E02.FRENCH.1080p.WEB.H264", daysOld = 300),
                item(guid = "german", title = "Show.S01E02.GERMAN.1080p.WEB.H264", daysOld = 1),
                item(guid = "vostfr", title = "Show.S01E02.VOSTFR.1080p.WEB.H264", daysOld = 1),
            ),
            failedIds = emptySet(),
            now = now,
            language = Language.FRENCH,
            untaggedFits = false,
        )

        assertEquals(
            expected = listOf("french", "multi", "untagged"),
            actual = ranked.map { it.id },
        )
    }

    @Test
    fun `an original language releases never name drops every dub and keeps untagged first`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "french", title = "Sample.Series.S01E01.FR.HDTV-720p.AAC.2.0.x264-2B1C", daysOld = 1),
                item(guid = "vostfr", title = "Sample.Series.S01E01.VOSTFR.1080p.WEB.H264", daysOld = 1),
                item(guid = "dual", title = "Sample.Series.S01E01.DUAL.1080p.WEB.H264", daysOld = 1),
                item(guid = "untagged", title = "[GroupA] Sample Series - 01 (1080p)", daysOld = 300),
            ),
            failedIds = emptySet(),
            now = now,
            language = null,
            untaggedFits = true,
        )

        assertEquals(
            expected = listOf("untagged", "dual"),
            actual = ranked.map { it.id },
        )
    }

    @Test
    fun `words in a title are not read as tags`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "italian-word", title = "Italian.Recipe.2020.1080p.BluRay.x264"),
                item(guid = "french-word", title = "French.Story.2021.1080p.WEB-DL"),
                item(guid = "trilogy", title = "Trilogy.of.Tales.2018.1080p.BluRay"),
                item(guid = "collection", title = "Collection.Notes.S01E01.1080p.WEB"),
                item(guid = "dub", title = "Italian.Recipe.2020.iTALiAN.1080p.BluRay"),
                item(guid = "box-set", title = "Sample.Trilogy.2019-2023.1080p.BluRay"),
            ),
            failedIds = emptySet(),
            now = now,
            language = Language.ENGLISH,
            untaggedFits = true,
        )

        assertEquals(
            expected = listOf("italian-word", "french-word", "trilogy", "collection"),
            actual = ranked.map { it.id },
        )
    }

    @Test
    fun `subtitle languages are not read as dubs`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "multi-sub", title = "[Group-B] Show - 01 [1080p][ENG][POR-BR][SPA][ITA][RUS]"),
                item(guid = "eng-sub", title = "Show.S01E01.1080p.WEB.Eng.Sub"),
                item(guid = "english-subs", title = "Show S01E01 1080p WEB English-Subs"),
            ),
            failedIds = emptySet(),
            now = now,
            language = null,
            untaggedFits = true,
        )

        assertEquals(
            expected = listOf("multi-sub", "eng-sub", "english-subs"),
            actual = ranked.map { it.id },
        )
    }

    @Test
    fun `preferred release group ranks first among live releases and falls back when failed or absent`() {
        val ranked = rankSources(
            items = listOf(
                item(guid = "other-new", title = "[GroupA] Show - 02 (1080p)", daysOld = 1),
                item(guid = "preferred-dual", title = "[GroupC] Show - 02 (1080p) [DUAL]", daysOld = 30),
                item(guid = "preferred-720", title = "[GroupC] Show - 02 (720p) [DUAL]", daysOld = 1),
                item(guid = "preferred-failed", title = "[GroupC] Show - 02 (1080p)", daysOld = 1),
            ),
            failedIds = setOf("preferred-failed"),
            now = now,
            language = null,
            untaggedFits = true,
            preferredReleaseGroup = "groupc",
        )

        assertEquals(
            expected = listOf("preferred-dual", "preferred-720", "other-new", "preferred-failed"),
            actual = ranked.map { it.id },
        )

        val fallback = rankSources(
            items = listOf(
                item(guid = "other-old", title = "Show.S01E02.1080p.WEB-TeamAlpha", daysOld = 20),
                item(guid = "other-new", title = "Show.S01E02.1080p.WEB-TeamBeta", daysOld = 2),
            ),
            failedIds = emptySet(),
            now = now,
            language = Language.ENGLISH,
            untaggedFits = true,
            preferredReleaseGroup = "groupc",
        )

        assertEquals(
            expected = listOf("other-new", "other-old"),
            actual = fallback.map { it.id },
        )
    }

    @Test
    fun `max quality ranks resolutions at or below the cap highest first and higher resolutions last`() {
        val items = listOf(
            item(guid = "unknown", title = "Movie.2021.WEB-DL.x264"),
            item(guid = "sd", title = "Movie.2021.480p.WEB-DL.x264"),
            item(guid = "hd720", title = "Movie.2021.720p.WEB-DL.x264"),
            item(guid = "hd1080", title = "Movie.2021.1080p.WEB-DL.x264"),
            item(guid = "uhd", title = "Movie.2021.2160p.WEB-DL.x265"),
        )

        fun ranked(maxQuality: MaxQuality) = rankSources(
            items = items,
            failedIds = emptySet(),
            now = now,
            language = Language.ENGLISH,
            untaggedFits = true,
            maxQuality = maxQuality,
        ).map { it.id }

        assertEquals(
            expected = listOf("uhd", "hd1080", "hd720", "sd", "unknown"),
            actual = ranked(MaxQuality.UHD_4K),
        )
        assertEquals(
            expected = listOf("hd1080", "hd720", "sd", "unknown", "uhd"),
            actual = ranked(MaxQuality.HD_1080P),
        )
        assertEquals(
            expected = listOf("hd720", "sd", "unknown", "hd1080", "uhd"),
            actual = ranked(MaxQuality.HD_720P),
        )
    }

    @Test
    fun `Newznab results parse`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:newznab="http://www.newznab.com/DTD/2010/feeds/attributes/"><channel>
              <item>
                <title>Sample.Movie.2020.1080p.BluRay.x264</title>
                <guid isPermaLink="true">https://indexer/details/abc</guid>
                <link>https://indexer/get/abc?apikey=k</link>
                <pubDate>Thu, 03 Sep 2026 10:00:00 +0000</pubDate>
                <enclosure url="https://indexer/get/abc" length="12345" type="application/x-nzb"/>
              </item>
            </channel></rss>
        """.trimIndent()

        val items = parseNewznab(xml)

        assertEquals(
            expected = listOf("Sample.Movie.2020.1080p.BluRay.x264" to 12345L),
            actual = items.map { it.title to it.sizeBytes },
        )
    }

    @Test
    fun `Newznab results cannot pull in a local file`() {
        val secret = createTempFile().apply { writeText("secret") }
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE rss [<!ENTITY leak SYSTEM "${secret.toUri()}">]>
            <rss version="2.0"><channel>
              <item><title>&leak;</title><guid>g</guid><link>https://indexer/get/g</link></item>
            </channel></rss>
        """.trimIndent()

        assertFails { parseNewznab(xml) }
    }
}
