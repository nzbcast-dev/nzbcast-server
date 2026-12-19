package nzbcast.server.sources

import java.util.Locale
import java.util.MissingResourceException

/**
 * A language to watch or read in, from the NZBCAST_LANGUAGE and NZBCAST_SUBTITLE_LANGUAGE settings. It decides which
 * releases are kept and ranked first, and which tracks play ([trackCodes]: ISO 639-1 and 639-2, as files tag tracks).
 * These are the languages releases name; a title's original language may be any other.
 */
enum class Language(
    val label: String,
    releaseTags: String,
    val trackCodes: List<String>,
) {
    ENGLISH(
        label = "English",
        releaseTags = "ENG|ENGLISH",
        trackCodes = listOf("en", "eng"),
    ),
    FRENCH(
        label = "French",
        releaseTags = "FRENCH|TRUEFRENCH|FR|VFF|VFQ|VFI|VF2",
        trackCodes = listOf("fr", "fre", "fra"),
    ),
    GERMAN(
        label = "German",
        releaseTags = "GERMAN",
        trackCodes = listOf("de", "ger", "deu"),
    ),
    ITALIAN(
        label = "Italian",
        releaseTags = "iTALiAN|ITA",
        trackCodes = listOf("it", "ita"),
    ),
    SPANISH(
        label = "Spanish",
        releaseTags = "SPANiSH|ESP|LATINO|CASTELLANO",
        trackCodes = listOf("es", "spa"),
    ),
    PORTUGUESE(
        label = "Portuguese",
        releaseTags = "PORTUGUESE",
        trackCodes = listOf("pt", "por"),
    ),
    DUTCH(
        label = "Dutch",
        releaseTags = "DUTCH",
        trackCodes = listOf("nl", "dut", "nld"),
    ),
    POLISH(
        label = "Polish",
        releaseTags = "POLISH",
        trackCodes = listOf("pl", "pol"),
    ),
    RUSSIAN(
        label = "Russian",
        releaseTags = "RUSSIAN|RUS",
        trackCodes = listOf("ru", "rus"),
    ),
    CZECH(
        label = "Czech",
        releaseTags = "CZECH",
        trackCodes = listOf("cs", "cze", "ces"),
    ),
    HUNGARIAN(
        label = "Hungarian",
        releaseTags = "HUNGARIAN",
        trackCodes = listOf("hu", "hun"),
    ),
    TURKISH(
        label = "Turkish",
        releaseTags = "TURKISH",
        trackCodes = listOf("tr", "tur"),
    ),
    HINDI(
        label = "Hindi",
        releaseTags = "HINDI",
        trackCodes = listOf("hi", "hin"),
    ),
    ;

    /** Matches a release name tagged as dubbed into this language. */
    val releaseTag = Regex("""(?i)\b($releaseTags)\b""")

    /** The setting's value, such as "fr". */
    val code: String get() = trackCodes.first()

    companion object {
        /** English when the setting is unset or unknown. */
        fun fromCode(code: String?): Language {
            val wanted = code
                ?.trim()
                ?.lowercase()

            return entries.firstOrNull { it.code == wanted } ?: ENGLISH
        }

        /** The Audio setting: null, when it is blank, plays each title in its original language. */
        fun audioSetting(code: String?): Language? = code?.takeIf { it.isNotBlank() }?.let(::fromCode)

        /**
         * The Subtitles setting: when it is blank, the [audio] setting's language, so a dub plays without needing
         * subtitles in another language; English when both are blank.
         */
        fun subtitleSetting(
            code: String?,
            audio: Language?,
        ): Language = code?.takeIf { it.isNotBlank() }?.let(::fromCode) ?: audio ?: ENGLISH
    }
}

// ISO 639-2 has two codes for these languages, and files use either; Locale knows only the second.
private val BIBLIOGRAPHIC_CODES = mapOf(
    "zh" to "chi", "el" to "gre", "fa" to "per", "ro" to "rum", "sk" to "slo", "is" to "ice", "sq" to "alb",
    "hy" to "arm", "eu" to "baq", "my" to "bur", "ka" to "geo", "mk" to "mac", "mi" to "mao", "ms" to "may",
    "bo" to "tib", "cy" to "wel",
)

// TMDB's own codes, outside ISO 639-1: "cn" is Cantonese, which files tag as Chinese or "yue"; "xx" is no language.
private val TMDB_CODES = mapOf(
    "cn" to listOf("yue", "zh", "zho", "chi"),
    "xx" to emptyList(),
)

/**
 * How files tag tracks in the language TMDB calls [code] (ISO 639-1, such as "ko"): "ko" and "kor". Empty for a
 * title with no spoken language, which any audio fits.
 */
fun trackCodes(code: String): List<String> {
    TMDB_CODES[code]?.let { return it }
    Language.entries.firstOrNull { it.code == code }?.let { return it.trackCodes }
    val threeLetter = try {
        Locale.forLanguageTag(code).isO3Language
    } catch (_: MissingResourceException) {
        null
    }
    return listOfNotNull(code, threeLetter?.takeIf { it.isNotEmpty() }, BIBLIOGRAPHIC_CODES[code]).distinct()
}
