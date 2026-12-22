package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** A movie's releases in each country. */
@Serializable
data class TmdbReleaseDates(val results: List<TmdbCountryReleases> = emptyList())
