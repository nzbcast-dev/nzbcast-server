package nzbcast.api

/** The tracks a release should start on, by ffprobe index; a null [subtitleIndex] starts with subtitles off. */
data class TrackChoice(
    val audioIndex: Int,
    val subtitleIndex: Int?,
)
