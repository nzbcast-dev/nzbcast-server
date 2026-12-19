package nzbcast.server.playback

import nzbcast.api.MediaTrack
import nzbcast.api.ProbedMedia
import nzbcast.api.TrackChoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrackChoosingTest {
    private val english = listOf("en", "eng")
    private val japanese = listOf("ja", "jpn")

    private fun media(
        audio: List<String?>,
        subtitles: List<Pair<String?, Boolean>> = emptyList(),
    ) = ProbedMedia(
        container = "matroska,webm",
        video = MediaTrack.Video(
            index = 0,
            codec = "h264",
        ),
        audio = audio.mapIndexed { index, language ->
            MediaTrack.Audio(
                index = 1 + index,
                codec = "aac",
                language = language,
            )
        },
        durationSeconds = 1440.0,
        subtitles = subtitles.mapIndexed { index, [language, forced] ->
            MediaTrack.Subtitle(
                index = 10 + index,
                codec = "ass",
                language = language,
                forced = forced,
            )
        },
    )

    private fun choose(
        media: ProbedMedia,
        audio: List<String> = japanese,
        subtitlesAlways: Boolean = false,
    ) = chooseTracks(
        media = media,
        audioCodes = audio,
        subtitleCodes = english,
        subtitlesAlways = subtitlesAlways,
    )

    @Test
    fun `dual audio anime starts in Japanese with full English subtitles, not signs`() {
        val dual = media(
            audio = listOf("eng", "jpn"),
            subtitles = listOf("eng" to true, "eng" to false),
        )

        assertEquals(
            expected = TrackChoice(audioIndex = 2, subtitleIndex = 11),
            actual = choose(dual),
        )
    }

    @Test
    fun `a release without the audio language is rejected`() {
        assertNull(choose(media(audio = listOf("fre"), subtitles = listOf("eng" to false))))
    }

    @Test
    fun `foreign audio without full subtitles in the subtitle language is rejected`() {
        assertNull(choose(media(audio = listOf("jpn"))))
        assertNull(choose(media(audio = listOf("jpn"), subtitles = listOf("eng" to true, "fre" to false))))
    }

    @Test
    fun `untagged tracks count as a match`() {
        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = 10),
            actual = choose(media(audio = listOf(null), subtitles = listOf("und" to false))),
        )
    }

    @Test
    fun `a title with no spoken language takes any audio and no full subtitles`() {
        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = null),
            actual = choose(media(audio = listOf("fre"), subtitles = listOf("eng" to false)), audio = emptyList()),
        )
    }

    @Test
    fun `audio in the subtitle language starts with forced subtitles only, or full ones when always`() {
        val englishRelease = media(
            audio = listOf("eng"),
            subtitles = listOf("eng" to false, "eng" to true),
        )

        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = 11),
            actual = choose(englishRelease, audio = english),
        )
        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = 10),
            actual = choose(englishRelease, audio = english, subtitlesAlways = true),
        )
        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = null),
            actual = choose(media(audio = listOf("eng")), audio = english),
        )
    }

    @Test
    fun `prefers regular dialogue over commentary, dubtitles, and SDH`() {
        val release = ProbedMedia(
            container = "matroska,webm",
            video = MediaTrack.Video(
                index = 0,
                codec = "hevc",
            ),
            audio = listOf(
                MediaTrack.Audio(
                    index = 1,
                    codec = "aac",
                    language = "jpn",
                ),
            ),
            durationSeconds = 1440.0,
            subtitles = listOf(
                MediaTrack.Subtitle(
                    index = 10,
                    codec = "ass",
                    language = "eng",
                    title = "Commentary",
                    commentary = true,
                ),
                MediaTrack.Subtitle(
                    index = 11,
                    codec = "ass",
                    language = "eng",
                    title = "English (SDH)",
                    hearingImpaired = true,
                ),
                MediaTrack.Subtitle(
                    index = 12,
                    codec = "ass",
                    language = "eng",
                    title = "English [Dubtitles]",
                ),
                MediaTrack.Subtitle(
                    index = 13,
                    codec = "ass",
                    language = "eng",
                    title = "English (Full)",
                ),
            ),
        )

        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = 13),
            actual = choose(release),
        )
    }

    @Test
    fun `falls back to SDH when no regular dialogue track exists, but rejects commentary-only`() {
        val sdhOnly = ProbedMedia(
            container = "matroska,webm",
            video = MediaTrack.Video(
                index = 0,
                codec = "hevc",
            ),
            audio = listOf(
                MediaTrack.Audio(
                    index = 1,
                    codec = "aac",
                    language = "jpn",
                ),
            ),
            durationSeconds = 1440.0,
            subtitles = listOf(
                MediaTrack.Subtitle(
                    index = 10,
                    codec = "subrip",
                    language = "eng",
                    title = "SDH",
                    hearingImpaired = true,
                ),
            ),
        )
        val commentaryOnly = sdhOnly.copy(
            subtitles = listOf(
                MediaTrack.Subtitle(
                    index = 10,
                    codec = "subrip",
                    language = "eng",
                    title = "Commentary",
                    commentary = true,
                ),
            ),
        )

        assertEquals(
            expected = TrackChoice(audioIndex = 1, subtitleIndex = 10),
            actual = choose(sdhOnly),
        )
        assertNull(choose(commentaryOnly))
    }
}
