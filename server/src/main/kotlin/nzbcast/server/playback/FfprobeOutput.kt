package nzbcast.server.playback

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The subset of `ffprobe -show_format -show_streams -of json` output that NzbCast reads. */
@Serializable
internal data class FfprobeOutput(
    val format: Format? = null,
    val streams: List<Stream> = emptyList(),
) {
    @Serializable
    data class Format(
        @SerialName("format_name")
        val formatName: String? = null,
        val duration: String? = null,
        val size: String? = null,
        @SerialName("bit_rate")
        val bitRate: String? = null,
    )

    @Serializable
    data class Stream(
        val index: Int = 0,
        @SerialName("codec_name")
        val codecName: String = "",
        @SerialName("codec_type")
        val codecType: CodecType = CodecType.OTHER,
        val width: Int? = null,
        val height: Int? = null,
        val profile: String? = null,
        @SerialName("pix_fmt")
        val pixelFormat: String? = null,
        @SerialName("avg_frame_rate")
        val averageFrameRate: String? = null,
        @SerialName("r_frame_rate")
        val realFrameRate: String? = null,
        val channels: Int? = null,
        @SerialName("channel_layout")
        val channelLayout: String? = null,
        @SerialName("sample_rate")
        val sampleRate: String? = null,
        @SerialName("bit_rate")
        val bitRate: String? = null,
        val disposition: Disposition? = null,
        val tags: Tags? = null,
    )

    @Serializable
    enum class CodecType {
        @SerialName("video")
        VIDEO,

        @SerialName("audio")
        AUDIO,

        @SerialName("subtitle")
        SUBTITLE,

        OTHER,
    }

    @Serializable
    data class Disposition(
        @SerialName("attached_pic")
        val attachedPicture: Int = 0,
        val forced: Int = 0,
        @SerialName("hearing_impaired")
        val hearingImpaired: Int = 0,
        val comment: Int = 0,
    )

    @Serializable
    data class Tags(
        val language: String? = null,
        val title: String? = null,
        @SerialName("BPS")
        val bitsPerSecond: String? = null,
    )
}
