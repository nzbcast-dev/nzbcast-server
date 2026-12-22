package nzbcast.server.library

/**
 * How far the viewer got in an episode: the part of its release played (1 when watched), where they stopped, and when.
 */
data class EpisodeProgress(
    val watchedFraction: Double,
    val positionSeconds: Double,
    val lastPlayedAt: Long,
)
