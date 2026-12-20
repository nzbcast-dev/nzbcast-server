package nzbcast.server.library

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert

/** Remembers the release group last watched through for each series, so future episodes prefer the same group. */
class SeriesReleaseGroupStore(private val database: Database) {
    suspend fun groupFor(tmdbId: Int): String? = database.query {
        SeriesReleaseGroupTable
            .selectAll()
            .where { SeriesReleaseGroupTable.tmdbId eq tmdbId }
            .singleOrNull()
            ?.get(SeriesReleaseGroupTable.releaseGroup)
    }

    suspend fun remember(
        tmdbId: Int,
        releaseGroup: String,
    ) = database.query {
        val current = SeriesReleaseGroupTable
            .selectAll()
            .where { SeriesReleaseGroupTable.tmdbId eq tmdbId }
            .singleOrNull()
            ?.get(SeriesReleaseGroupTable.releaseGroup)
        if (current == releaseGroup) return@query
        SeriesReleaseGroupTable.upsert {
            it[SeriesReleaseGroupTable.tmdbId] = tmdbId
            it[SeriesReleaseGroupTable.releaseGroup] = releaseGroup
            it[updatedAt] = System.currentTimeMillis()
        }
        Unit
    }
}
