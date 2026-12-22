package nzbcast.server.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbCountryReleases(
    @SerialName("iso_3166_1") val country: String,
    @SerialName("release_dates") val releases: List<TmdbRelease> = emptyList(),
)
