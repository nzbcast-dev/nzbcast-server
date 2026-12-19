package nzbcast.shared

import kotlinx.serialization.Serializable

/**
 * What Continue plays: a partly watched item from its position, or a show's next episode from the start.
 * [sourceId] and [durationSeconds] describe the release the position was saved on; another release of the same
 * episode can be longer or shorter (PAL speed-up, a cut intro), so a resume on it goes by fraction instead.
 */
@Serializable
data class ResumePoint(
    val target: PlayTarget,
    val positionSeconds: Double,
    val durationSeconds: Double = 0.0,
    val sourceId: String? = null,
)
