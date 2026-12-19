package nzbcast.server.sources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanguagePreferencesTest {
    @Test
    fun `a blank Audio setting plays each title in its original language`() {
        assertNull(Language.audioSetting(""))
        assertNull(Language.audioSetting(null))
        assertEquals(
            expected = Language.FRENCH,
            actual = Language.audioSetting("fr"),
        )
    }

    @Test
    fun `a blank Subtitles setting follows a chosen audio language`() {
        assertEquals(
            expected = Language.FRENCH,
            actual = Language.subtitleSetting(
                code = "",
                audio = Language.FRENCH,
            ),
        )
        assertEquals(
            expected = Language.ENGLISH,
            actual = Language.subtitleSetting(
                code = null,
                audio = null,
            ),
        )
        assertEquals(
            expected = Language.GERMAN,
            actual = Language.subtitleSetting(
                code = "de",
                audio = Language.FRENCH,
            ),
        )
    }

    @Test
    fun `original audio uses the title's language, even one releases never name`() {
        val preferences = LanguagePreferences(
            audio = null,
            subtitles = Language.ENGLISH,
            subtitlesAlways = false,
        )

        assertEquals(
            expected = listOf("ja", "jpn"),
            actual = preferences.audioCodes(originalLanguage = "ja"),
        )
        assertEquals(
            expected = listOf("zh", "zho", "chi"),
            actual = preferences.audioCodes(originalLanguage = "zh"),
        )
        assertEquals(
            expected = Language.FRENCH.trackCodes,
            actual = preferences.audioCodes(originalLanguage = "fr"),
        )
    }

    @Test
    fun `Cantonese matches Chinese tracks and no language matches any`() {
        val preferences = LanguagePreferences(
            audio = null,
            subtitles = Language.ENGLISH,
            subtitlesAlways = false,
        )

        assertEquals(
            expected = listOf("yue", "zh", "zho", "chi"),
            actual = preferences.audioCodes(originalLanguage = "cn"),
        )
        assertEquals(
            expected = emptyList(),
            actual = preferences.audioCodes(originalLanguage = "xx"),
        )
    }

    @Test
    fun `a chosen audio language ignores the title's`() {
        val preferences = LanguagePreferences(
            audio = Language.ENGLISH,
            subtitles = Language.ENGLISH,
            subtitlesAlways = false,
        )

        assertEquals(
            expected = Language.ENGLISH.trackCodes,
            actual = preferences.audioCodes(originalLanguage = "ja"),
        )
    }
}
