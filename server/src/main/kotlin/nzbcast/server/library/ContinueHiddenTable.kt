package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/** Titles removed from Continue watching. Progress newer than [hiddenAt] brings a title back. */
object ContinueHiddenTable : Table("continue_hidden") {
    val type = varchar("type", 8)
    val tmdbId = integer("tmdb_id")
    val hiddenAt = long("hidden_at")

    override val primaryKey = PrimaryKey(type, tmdbId)
}
