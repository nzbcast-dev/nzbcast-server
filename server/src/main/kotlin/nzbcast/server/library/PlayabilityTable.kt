package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/** Movies and shows tested for a release that plays, and when. */
object PlayabilityTable : Table("playability") {
    val type = varchar("type", 16)
    val tmdbId = integer("tmdb_id")
    val plays = bool("plays")
    val checkedAt = long("checked_at")

    override val primaryKey = PrimaryKey(type, tmdbId)
}
