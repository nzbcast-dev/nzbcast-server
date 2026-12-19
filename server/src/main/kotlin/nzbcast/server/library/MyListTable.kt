package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/** Titles the user saved. Name, year and poster are kept so the row needs no TMDB call. */
object MyListTable : Table("my_list") {
    val type = varchar("type", 8)
    val tmdbId = integer("tmdb_id")
    val name = varchar("name", 512)
    val year = integer("year").nullable()
    val posterUrl = varchar("poster_url", 512).nullable()
    val addedAt = long("added_at")

    override val primaryKey = PrimaryKey(type, tmdbId)
}
