package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/** Movies and episodes whose every release was dead when last tried; season and episode are 0 for a movie. */
object UnavailableTable : Table("unavailable") {
    val kind = varchar("kind", 16)
    val tmdbId = integer("tmdb_id")
    val season = integer("season")
    val episode = integer("episode")
    val markedAt = long("marked_at")

    override val primaryKey = PrimaryKey(kind, tmdbId, season, episode)
}
