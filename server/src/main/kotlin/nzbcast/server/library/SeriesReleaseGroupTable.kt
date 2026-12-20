package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/** Preferred release group remembered per TV series (keyed by TMDB show id). */
object SeriesReleaseGroupTable : Table("series_release_group") {
    val tmdbId = integer("tmdb_id")
    val releaseGroup = varchar("release_group", 128)
    val updatedAt = long("updated_at")

    override val primaryKey = PrimaryKey(tmdbId)
}
