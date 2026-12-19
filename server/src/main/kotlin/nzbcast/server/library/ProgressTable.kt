package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/** One row per movie or episode played. Movies use season and episode 0. */
object ProgressTable : Table("progress") {
    val type = varchar("type", 8)
    val tmdbId = integer("tmdb_id")
    val season = integer("season")
    val episode = integer("episode")
    val positionSeconds = double("position_seconds")
    val durationSeconds = double("duration_seconds")
    val watched = bool("watched")
    val updatedAt = long("updated_at")
    val sourceId = varchar("source_id", 512).nullable()
    // ponytail: title fields repeat on every row; move them to a titles table if progress grows large.
    val name = varchar("name", 512)
    val year = integer("year").nullable()
    val posterUrl = varchar("poster_url", 512).nullable()

    override val primaryKey = PrimaryKey(type, tmdbId, season, episode)
}
