package nzbcast.shared

import kotlinx.serialization.Serializable

/** Marks every episode of one [season] of [title] (all regular seasons when null) watched, or clears them. */
@Serializable
data class SeriesWatchedChange(
    val title: TitleSummary,
    val season: Int?,
    val watched: Boolean,
)
