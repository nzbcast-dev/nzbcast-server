package nzbcast.shared

import kotlinx.serialization.Serializable

/** Where playback of [target] stopped. [title] lets the server list the title without asking TMDB again. */
@Serializable
data class ProgressReport(
    val title: TitleSummary,
    val target: PlayTarget,
    val positionSeconds: Double,
    val durationSeconds: Double,
    /** The release that played, so a resume can ask for it again. */
    val sourceId: String? = null,
)
