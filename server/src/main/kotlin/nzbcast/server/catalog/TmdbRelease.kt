package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** One release of a movie; many carry an empty age rating. */
@Serializable
data class TmdbRelease(val certification: String = "")
