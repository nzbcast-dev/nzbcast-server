package nzbcast.server.catalog

import kotlinx.serialization.Serializable

@Serializable
data class TmdbGenre(
    val id: Int = 0,
    val name: String,
)
