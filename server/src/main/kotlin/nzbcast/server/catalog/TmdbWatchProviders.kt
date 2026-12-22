package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** Where a title can be watched, by region code; a region with nowhere to watch it is missing. */
@Serializable
data class TmdbWatchProviders(val results: Map<String, TmdbRegionProviders>)
