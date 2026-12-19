package nzbcast.server.sources

import java.time.ZonedDateTime

/** One search result. link is the NZB download URL, which carries the indexer key. */
data class NewznabItem(
    val guid: String,
    val title: String,
    val link: String,
    val sizeBytes: Long,
    val published: ZonedDateTime?,
)
