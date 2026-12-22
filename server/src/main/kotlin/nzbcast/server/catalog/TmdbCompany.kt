package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** A network, or a production company. */
@Serializable
data class TmdbCompany(val name: String)
