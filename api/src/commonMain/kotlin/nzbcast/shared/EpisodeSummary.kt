package nzbcast.shared

import kotlinx.serialization.Serializable

@Serializable
data class EpisodeSummary(
    val season: Int,
    val number: Int,
    val name: String,
    val overview: String,
    val stillUrl: String?,
    val airDate: String?,
    val runtimeMinutes: Int?,
    /** 0 when never started, 1 when watched. */
    val watchedFraction: Double = 0.0,
    /** Where the viewer stopped, on the release they played; 0 when never started. */
    val positionSeconds: Double = 0.0,
    /** When the viewer last played it, in epoch milliseconds. */
    val lastPlayedAt: Long? = null,
    /** Every release was dead when last tried. */
    val unavailable: Boolean = false,
)
