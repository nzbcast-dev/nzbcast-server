package nzbcast.server.catalog

import kotlinx.serialization.Serializable

@Serializable
data class TmdbGenreList(
    val genres: List<TmdbGenre> = emptyList(),
)
