package nzbcast.shared

import kotlinx.serialization.Serializable

/** One release of a title on an indexer. resolution is the vertical pixel count read from the name. */
@Serializable
data class Source(
    val id: String,
    val releaseName: String,
    val sizeBytes: Long,
    val ageDays: Int?,
    val resolution: Int?,
    val previouslyFailed: Boolean,
)
