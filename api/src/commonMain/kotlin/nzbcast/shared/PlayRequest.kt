package nzbcast.shared

import kotlinx.serialization.Serializable

/**
 * sourceId: play exactly that source. preferredSourceId: try it first (the release a resume point was saved on),
 * then fall back through the ranked list. Neither: start from the best-ranked source.
 */
@Serializable
data class PlayRequest(
    val target: PlayTarget,
    val sourceId: String? = null,
    val preferredSourceId: String? = null,
    /** A release that stopped delivering mid-play; marked failed before another is chosen. */
    val failedSourceId: String? = null,
)
