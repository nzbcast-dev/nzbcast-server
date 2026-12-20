package nzbcast.server.library

import nzbcast.shared.PlayTarget
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert

/**
 * Movies and episodes with no release that plays, so they show as unavailable until a later try finds one that does.
 * Marks from before [forgetBefore] (epoch milliseconds) or older than [maxAgeMillis] no longer count, as with failed
 * releases: new settings or reposts may reach what failed before.
 */
class UnavailableStore(
    private val database: Database,
    private val forgetBefore: Long = 0,
    private val maxAgeMillis: Long = DEFAULT_FAILURE_TTL_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun mark(target: PlayTarget) = database.query {
        UnavailableTable.upsert {
            it[kind] = target.kind
            it[tmdbId] = target.tmdbId
            it[season] = target.seasonNumber
            it[episode] = target.episodeNumber
            it[markedAt] = clock()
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

    suspend fun count(): Long = database.query {
        val cutoff = effectiveCutoff()
        UnavailableTable
            .selectAll()
            .where { UnavailableTable.markedAt greater cutoff }
            .count()
    }

    suspend fun clearAll() = database.query {
        UnavailableTable.deleteAll()
        Unit
    }

    suspend fun isMovieUnavailable(tmdbId: Int): Boolean = database.query {
        val cutoff = effectiveCutoff()
        UnavailableTable
            .selectAll()
            .where {
                (UnavailableTable.kind eq MOVIE) and
                    (UnavailableTable.tmdbId eq tmdbId) and
                    (UnavailableTable.markedAt greater cutoff)
            }
            .any()
    }

    /** The numbers of the unavailable episodes in one season. */
    suspend fun unavailableEpisodes(
        showId: Int,
        season: Int,
    ): Set<Int> = database.query {
        val cutoff = effectiveCutoff()
        UnavailableTable
            .selectAll()
            .where {
                (UnavailableTable.kind eq EPISODE) and
                    (UnavailableTable.tmdbId eq showId) and
                    (UnavailableTable.season eq season) and
                    (UnavailableTable.markedAt greater cutoff)
            }
            .map { it[UnavailableTable.episode] }
            .toSet()
    }

    private fun effectiveCutoff(): Long = maxOf(forgetBefore, clock() - maxAgeMillis)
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
