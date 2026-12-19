package nzbcast.server.library

import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import nzbcast.shared.MediaType
import nzbcast.shared.TitleSummary

/** The titles saved to My List, newest first. */
class MyListStore(private val database: Database) {
    suspend fun all(): List<TitleSummary> = database.query {
        MyListTable.selectAll()
            .orderBy(MyListTable.addedAt, SortOrder.DESC)
            .map { row ->
                TitleSummary(
                    tmdbId = row[MyListTable.tmdbId],
                    type = MediaType.valueOf(row[MyListTable.type]),
                    name = row[MyListTable.name],
                    year = row[MyListTable.year],
                    posterUrl = row[MyListTable.posterUrl],
                )
            }
    }

    suspend fun contains(
        type: MediaType,
        tmdbId: Int,
    ): Boolean = database.query {
        MyListTable.selectAll()
            .where { (MyListTable.type eq type.name) and (MyListTable.tmdbId eq tmdbId) }
            .empty()
            .not()
    }

    suspend fun add(title: TitleSummary) = database.query {
        MyListTable.upsert {
            it[type] = title.type.name
            it[tmdbId] = title.tmdbId
            it[name] = title.name
            it[year] = title.year
            it[posterUrl] = title.posterUrl
            it[addedAt] = System.currentTimeMillis()
        }
        Unit
    }

    suspend fun remove(
        type: MediaType,
        tmdbId: Int,
    ) = database.query {
        MyListTable.deleteWhere { (MyListTable.type eq type.name) and (MyListTable.tmdbId eq tmdbId) }
        Unit
    }
}
