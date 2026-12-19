package nzbcast.server.playback

import nzbcast.api.MediaTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ProbedMediaTest {
    @Test
    fun `reads tracks and languages from ffprobe output, skipping cover art`() {
        val media = assertNotNull(parseProbedMedia(MKV_HEVC_EAC3))

        assertEquals("matroska,webm", media.container)
        assertEquals(7265.3, media.durationSeconds)
        assertEquals(12_345_678_900L, media.sizeBytes)
        assertEquals(13_593_926L, media.bitRate)
        assertEquals(
            expected = MediaTrack.Video(
                index = 1,
                codec = "hevc",
                language = "eng",
                width = 3840,
                height = 2160,
                profile = "Main 10",
                pixelFormat = "yuv420p10le",
                frameRate = 24000.0 / 1001.0,
                bitRate = 12_000_000L,
            ),
            actual = media.video,
        )
        assertEquals(
            expected = listOf(
                MediaTrack.Audio(
                    index = 2,
                    codec = "eac3",
                    language = "eng",
                    channels = 6,
                    channelLayout = "5.1(side)",
                    sampleRate = 48000,
                    bitRate = 640_000L,
                ),
                MediaTrack.Audio(
                    index = 3,
                    codec = "ac3",
                    language = "jpn",
                    channels = 2,
                    channelLayout = "stereo",
                    sampleRate = 48000,
                    bitRate = 384_000L,
                ),
            ),
            actual = media.audio,
        )
        assertEquals(listOf(4 to false, 5 to true), media.subtitles.map { it.index to it.forced })
        assertEquals("SDH", media.subtitles.first().title)
        assertEquals(listOf(true, false), media.subtitles.map { it.hearingImpaired })
    }

    @Test
    fun `classifies signs, hearing-impaired, and commentary subtitles from flags and titles`() {
        val anime = """
            {
              "streams": [
                {"index": 0, "codec_name": "hevc", "codec_type": "video"},
                {"index": 1, "codec_name": "ass", "codec_type": "subtitle",
                 "tags": {"language": "eng", "title": "Signs & Songs"}},
                {"index": 2, "codec_name": "ass", "codec_type": "subtitle",
                 "tags": {"language": "eng", "title": "Dialogue & Signs"}},
                {"index": 3, "codec_name": "ass", "codec_type": "subtitle",
                 "tags": {"language": "eng", "title": "English (Full + Signs)"}},
                {"index": 4, "codec_name": "subrip", "codec_type": "subtitle",
                 "disposition": {"hearing_impaired": 1}, "tags": {"language": "eng"}},
                {"index": 5, "codec_name": "subrip", "codec_type": "subtitle",
                 "tags": {"language": "eng", "title": "English [CC]"}},
                {"index": 6, "codec_name": "subrip", "codec_type": "subtitle",
                 "disposition": {"comment": 1}, "tags": {"language": "eng"}},
                {"index": 7, "codec_name": "subrip", "codec_type": "subtitle",
                 "tags": {"language": "eng", "title": "Director's Commentary"}}
              ],
              "format": {"format_name": "matroska,webm", "duration": "1440.0"}
            }
        """.trimIndent()

        val subtitles = assertNotNull(parseProbedMedia(anime)).subtitles
        assertEquals(
            expected = listOf(true, false, false, false, false, false, false),
            actual = subtitles.map { it.forced },
        )
        assertEquals(
            expected = listOf(false, false, false, true, true, false, false),
            actual = subtitles.map { it.hearingImpaired },
        )
        assertEquals(
            expected = listOf(false, false, false, false, false, true, true),
            actual = subtitles.map { it.commentary },
        )
    }

    @Test
    fun `ignores unknown codec types and non-numeric strings like N A`() {
        val mixed = """
            {
              "streams": [
                {"index": 0, "codec_name": "h264", "codec_type": "video", "bit_rate": "N/A"},
                {"index": 1, "codec_name": "ttf", "codec_type": "attachment"},
                {"index": 2, "codec_name": "bin_data", "codec_type": "data"}
              ],
              "format": {
                "format_name": "matroska,webm",
                "duration": "N/A",
                "size": "N/A",
                "bit_rate": "N/A"
              }
            }
        """.trimIndent()

        val media = assertNotNull(
            parseProbedMedia(
                json = mixed,
                fallbackSizeBytes = 1234L,
            ),
        )
        assertEquals(0.0, media.durationSeconds)
        assertEquals(1234L, media.sizeBytes)
        assertNull(media.bitRate)
        assertNull(media.video.bitRate)
    }

    @Test
    fun `uses fallback size only when format size is absent`() {
        val withoutSize = """
            {
              "streams": [{"index": 0, "codec_name": "h264", "codec_type": "video"}],
              "format": {"format_name": "matroska,webm", "duration": "100.0"}
            }
        """.trimIndent()
        val withSize = """
            {
              "streams": [{"index": 0, "codec_name": "h264", "codec_type": "video"}],
              "format": {"format_name": "matroska,webm", "duration": "100.0", "size": "999"}
            }
        """.trimIndent()

        assertEquals(
            expected = 555L,
            actual = parseProbedMedia(
                json = withoutSize,
                fallbackSizeBytes = 555L,
            )?.sizeBytes,
        )
        assertEquals(
            expected = 999L,
            actual = parseProbedMedia(
                json = withSize,
                fallbackSizeBytes = 555L,
            )?.sizeBytes,
        )
    }

    @Test
    fun `falls back from avg_frame_rate to r_frame_rate when zero or invalid`() {
        val fallbackRate = """
            {
              "streams": [{
                "index": 0,
                "codec_name": "h264",
                "codec_type": "video",
                "avg_frame_rate": "0/0",
                "r_frame_rate": "30/1"
              }],
              "format": {"format_name": "mp4", "duration": "60.0"}
            }
        """.trimIndent()
        val bothZero = """
            {
              "streams": [{
                "index": 0,
                "codec_name": "h264",
                "codec_type": "video",
                "avg_frame_rate": "0/0",
                "r_frame_rate": "0/0"
              }],
              "format": {"format_name": "mp4", "duration": "60.0"}
            }
        """.trimIndent()

        assertEquals(30.0, parseProbedMedia(fallbackRate)?.video?.frameRate)
        assertNull(parseProbedMedia(bothZero)?.video?.frameRate)
    }

    @Test
    fun `refuses output with no video stream`() {
        val audioOnly = """{"format":{"format_name":"mp3"},"streams":[{"index":0,"codec_type":"audio"}]}"""
        assertNull(parseProbedMedia(audioOnly))
        assertNull(parseProbedMedia("not json"))
    }
}

private val MKV_HEVC_EAC3 = """
{
  "streams": [
    {"index": 0, "codec_name": "mjpeg", "codec_type": "video", "disposition": {"attached_pic": 1}},
    {
      "index": 1,
      "codec_name": "hevc",
      "codec_type": "video",
      "profile": "Main 10",
      "width": 3840,
      "height": 2160,
      "pix_fmt": "yuv420p10le",
      "avg_frame_rate": "24000/1001",
      "tags": {"language": "eng", "BPS": "12000000"}
    },
    {
      "index": 2,
      "codec_name": "eac3",
      "codec_type": "audio",
      "channels": 6,
      "channel_layout": "5.1(side)",
      "sample_rate": "48000",
      "bit_rate": "640000",
      "tags": {"language": "eng"}
    },
    {
      "index": 3,
      "codec_name": "ac3",
      "codec_type": "audio",
      "channels": 2,
      "channel_layout": "stereo",
      "sample_rate": "48000",
      "tags": {"language": "jpn", "BPS": "384000"}
    },
    {"index": 4, "codec_name": "subrip", "codec_type": "subtitle", "tags": {"language": "eng", "title": "SDH"}},
    {"index": 5, "codec_name": "ass", "codec_type": "subtitle", "disposition": {"forced": 1},
     "tags": {"language": "eng"}}
  ],
  "format": {
    "format_name": "matroska,webm",
    "duration": "7265.300000",
    "size": "12345678900",
    "bit_rate": "13593926"
  }
}
"""
