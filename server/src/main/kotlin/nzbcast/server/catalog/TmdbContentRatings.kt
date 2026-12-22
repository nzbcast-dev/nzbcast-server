package nzbcast.server.catalog

import kotlinx.serialization.Serializable

/** A show's age rating in each country. */
@Serializable
data class TmdbContentRatings(val results: List<TmdbContentRating> = emptyList())
