package nzbcast.server.sources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReleaseGroupTest {
    @Test
    fun `parses bracketed release groups and skips metadata prefixes`() {
        assertEquals(
            expected = "groupa",
            actual = parseReleaseGroup("[GroupA] Sample Show - 01 (1080p) [A1B2C3D4].mkv"),
        )
        assertEquals(
            expected = "group-b",
            actual = parseReleaseGroup("[Group-B] Show - 01 [1080p][ENG][POR-BR].mkv"),
        )
        assertEquals(
            expected = "groupc",
            actual = parseReleaseGroup("[1080p][GroupC] Show - 01 [HEVC x265 10bit][Dual-Audio]"),
        )
        assertEquals(
            expected = "groupd",
            actual = parseReleaseGroup("[HEVC] [GROUPD] Show - 01 [1080p]"),
        )
        assertEquals(
            expected = "groupa",
            actual = parseReleaseGroup("[1080p x265][GroupA] Show - 01"),
        )
        assertEquals(
            expected = "team alpha",
            actual = parseReleaseGroup("[Team Alpha] Show - 01 [1080p]"),
        )
    }

    @Test
    fun `parses trailing hyphen groups after stripping extensions, CRCs, and uploader tags`() {
        assertEquals(
            expected = "teamalpha",
            actual = parseReleaseGroup("Show.S01E01.1080p.WEB-DL.DDP5.1.H.264-TeamAlpha.mkv"),
        )
        assertEquals(
            expected = "teambeta",
            actual = parseReleaseGroup("Show.S01E01.1080p.WEB-DL.DDP5.1.H.264-TeamBeta [A1B2C3D4].mkv"),
        )
        assertEquals(
            expected = "teamgamma",
            actual = parseReleaseGroup("Show.S01E01.2160p.WEB-DL.HDR.H.265-TEAMGAMMA-xpost"),
        )
        assertEquals(
            expected = "teamalpha",
            actual = parseReleaseGroup("[REQ] Show.S01E01.1080p.WEB-DL.H264-TeamAlpha-Obfuscated"),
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
        assertNull(parseReleaseGroup("Alpha-Beta"))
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
