package nzbcast.server.library

import nzbcast.shared.PlayTarget
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert

/**
 * Movies and episodes with no release that plays, so they show as unavailable until a later try finds one that does.
 * Marks from before [forgetBefore] (epoch milliseconds) no longer count, as with failed releases: new settings may
 * reach what the old ones could not.
 */
class UnavailableStore(
    private val database: Database,
    private val forgetBefore: Long = 0,
) {
    suspend fun mark(target: PlayTarget) = database.query {
        UnavailableTable.upsert {
            it[kind] = target.kind
            it[tmdbId] = target.tmdbId
            it[season] = target.seasonNumber
            it[episode] = target.episodeNumber
            it[markedAt] = System.currentTimeMillis()
        }
        Unit
    }

    suspend fun clear(target: PlayTarget) = database.query {
        UnavailableTable.deleteWhere {
            (kind eq target.kind) and
                (tmdbId eq target.tmdbId) and
                (season eq target.seasonNumber) and
                (episode eq target.episodeNumber)
        }
        Unit
    }

    suspend fun isMovieUnavailable(tmdbId: Int): Boolean = database.query {
        UnavailableTable
            .selectAll()
            .where {
                (UnavailableTable.kind eq MOVIE) and
                    (UnavailableTable.tmdbId eq tmdbId) and
                    (UnavailableTable.markedAt greater forgetBefore)
            }
            .any()
    }

    /** The numbers of the unavailable episodes in one season. */
    suspend fun unavailableEpisodes(
        showId: Int,
        season: Int,
    ): Set<Int> = database.query {
        UnavailableTable
            .selectAll()
            .where {
                (UnavailableTable.kind eq EPISODE) and
                    (UnavailableTable.tmdbId eq showId) and
                    (UnavailableTable.season eq season) and
                    (UnavailableTable.markedAt greater forgetBefore)
            }
            .map { it[UnavailableTable.episode] }
            .toSet()
    }
}

private const val MOVIE = "movie"
private const val EPISODE = "episode"

private val PlayTarget.kind: String
    get() = when (this) {
        is PlayTarget.Movie -> MOVIE
        is PlayTarget.Episode -> EPISODE
    }

private val PlayTarget.tmdbId: Int
    get() = when (this) {
        is PlayTarget.Movie -> tmdbId
        is PlayTarget.Episode -> tmdbId
    }

private val PlayTarget.seasonNumber: Int
    get() = (this as? PlayTarget.Episode)?.season ?: 0

private val PlayTarget.episodeNumber: Int
    get() = (this as? PlayTarget.Episode)?.episode ?: 0
