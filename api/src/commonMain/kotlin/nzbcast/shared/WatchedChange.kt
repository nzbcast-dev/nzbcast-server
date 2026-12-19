package nzbcast.shared

import kotlinx.serialization.Serializable

/** Marks [target] of [title] watched, or clears its progress when [watched] is false. */
@Serializable
data class WatchedChange(
    val title: TitleSummary,
    val target: PlayTarget,
    val watched: Boolean,
)
