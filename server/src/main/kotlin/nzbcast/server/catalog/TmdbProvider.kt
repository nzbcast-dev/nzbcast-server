package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A service that offers a title; see [TrendingSource] for the ones that matter here. */
@Serializable
data class TmdbProvider(@SerialName("provider_id") val id: Int)
