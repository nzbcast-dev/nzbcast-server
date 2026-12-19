package nzbcast.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface PlayResult {
    @Serializable
    @SerialName("started")
    data class Started(
        val streamUrl: String,
        val source: Source,
        /** The audio language's track codes, for mpv's alang. */
        val languageCodes: List<String> = listOf("en", "eng"),
        /** The subtitle language's track codes, for mpv's slang. */
        val subtitleCodes: List<String> = languageCodes,
        /** Full subtitles on, not only forced ones. */
        val subtitlesAlways: Boolean = false,
    ) : PlayResult

    @Serializable
    @SerialName("failed")
    data class Failed(val why: PlayFailure) : PlayResult
}
