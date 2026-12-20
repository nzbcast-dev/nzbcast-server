package nzbcast.server.sources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReleaseGroupTest {
    @Test
    fun `parses bracketed fansub groups and skips metadata prefixes`() {
        assertEquals(
            expected = "subsplease",
            actual = parseReleaseGroup("[SubsPlease] Frieren - 01 (1080p) [A1B2C3D4].mkv"),
        )
        assertEquals(
            expected = "erai-raws",
            actual = parseReleaseGroup("[Erai-raws] Show - 01 [1080p][ENG][POR-BR].mkv"),
        )
        assertEquals(
            expected = "judas",
            actual = parseReleaseGroup("[1080p][Judas] Show - 01 [HEVC x265 10bit][Dual-Audio]"),
        )
        assertEquals(
            expected = "ember",
            actual = parseReleaseGroup("[HEVC] [EMBER] Show - 01 [1080p]"),
        )
        assertEquals(
            expected = "subsplease",
            actual = parseReleaseGroup("[1080p x265][SubsPlease] Show - 01"),
        )
        assertEquals(
            expected = "anime time",
            actual = parseReleaseGroup("[Anime Time] Show - 01 [1080p]"),
        )
    }

    @Test
    fun `parses trailing scene and P2P groups after stripping extensions, CRCs, and uploader tags`() {
        assertEquals(
            expected = "ntb",
            actual = parseReleaseGroup("Show.S01E01.1080p.NF.WEB-DL.DDP5.1.H.264-NTb.mkv"),
        )
        assertEquals(
            expected = "flux",
            actual = parseReleaseGroup("Show.S01E01.1080p.AMZN.WEB-DL.DDP5.1.H.264-FLUX [A1B2C3D4].mkv"),
        )
        assertEquals(
            expected = "sparks",
            actual = parseReleaseGroup("Show.S01E01.2160p.WEB-DL.HDR.H.265-SPARKS-xpost"),
        )
        assertEquals(
            expected = "ntb",
            actual = parseReleaseGroup("[REQ] Show.S01E01.1080p.WEB-DL.H264-NTb-Obfuscated"),
        )
    }

    @Test
    fun `ignores non-group suffixes, hyphenated titles, and obfuscated names`() {
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-DL"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.Blu-Ray"))
        assertNull(parseReleaseGroup("Show.S01E01.FR.HDTV-720p"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-x265"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-H264"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB.English-Subs"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB.Dual-Audio"))
        assertNull(parseReleaseGroup("Show - 01 (1080p)"))
        assertNull(parseReleaseGroup("Spider-Man"))
        assertNull(parseReleaseGroup("a1b2c3d4e5f6a7b8c9d0"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-a1b2c3d4e5f6"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-Obfuscated"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-DL.DDP5.1.H264-DV"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.BluRay.DTS-MA"))
        assertNull(parseReleaseGroup("Show.S01E01.1080p.WEB-DL.DD5.1-DD"))
        assertNull(parseReleaseGroup("[Dual Audio] Show - 01 (1080p)"))
        assertNull(parseReleaseGroup("[ENG SUB] Show - 01 (1080p)"))
        assertNull(parseReleaseGroup("[1080p x265] Show - 01"))
        assertNull(parseReleaseGroup("[HEVC 10bit] Show - 01"))
        assertNull(parseReleaseGroup("[WEB DL] Show.S01E01"))
        assertNull(parseReleaseGroup("[Blu Ray] Show.S01E01"))
        assertNull(parseReleaseGroup(""))
    }
}
