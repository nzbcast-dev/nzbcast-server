package nzbcast.server.sources

/**
 * Maximum video resolution preferred when ranking releases (NZBCAST_MAX_QUALITY). Releases at or below [maxLines]
 * come first, highest resolution first; higher resolutions fall back to the end so playback still works when nothing
 * smaller exists.
 */
enum class MaxQuality(
    val code: String,
    val label: String,
    val maxLines: Int,
    private val aliases: Set<String>,
) {
    UHD_4K(
        code = "2160p",
        label = "4K (2160p)",
        maxLines = 2160,
        aliases = setOf("4k", "2160", "2160p"),
    ),
    HD_1080P(
        code = "1080p",
        label = "1080p",
        maxLines = 1080,
        aliases = setOf("1080", "1080p"),
    ),
    HD_720P(
        code = "720p",
        label = "720p",
        maxLines = 720,
        aliases = setOf("720", "720p"),
    ),
    ;

    fun rank(resolution: Int?): Int = when (this) {
        UHD_4K -> when (resolution) {
            2160 -> 0
            1080 -> 1
            720 -> 2
            576, 480 -> 3
            else -> 4
        }
        HD_1080P -> when (resolution) {
            1080 -> 0
            720 -> 1
            576, 480 -> 2
            2160 -> 4
            else -> 3
        }
        HD_720P -> when (resolution) {
            720 -> 0
            576, 480 -> 1
            1080 -> 3
            2160 -> 4
            else -> 2
        }
    }

    companion object {
        val DEFAULT: MaxQuality = HD_1080P

        /** [DEFAULT] when the setting is blank or unknown. */
        fun fromSetting(value: String?): MaxQuality {
            val normalized = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { normalized in it.aliases } ?: DEFAULT
        }
    }
}
