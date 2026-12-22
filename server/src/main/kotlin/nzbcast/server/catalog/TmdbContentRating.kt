package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbContentRating(
    @SerialName("iso_3166_1") val country: String,
    val rating: String = "",
)
