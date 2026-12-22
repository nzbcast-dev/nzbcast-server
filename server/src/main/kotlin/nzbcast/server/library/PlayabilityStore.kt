package nzbcast.server.library

import nzbcast.shared.MediaType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import kotlin.time.Duration.Companion.days

private val PLAYS_TTL = 7.days
private val FAILS_TTL = 1.days

/**
 * Which movies and shows were found to play, or not. One that plays is due another test after [PLAYS_TTL], and one that
 * does not after [FAILS_TTL], or once settings change ([forgetBefore], epoch milliseconds): new ones may reach what
 * failed before.
 */
class PlayabilityStore(
    private val database: Database,
    private val forgetBefore: Long = 0,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun record(
        type: MediaType,
        tmdbId: Int,
        plays: Boolean,
    ) = database.query {
        PlayabilityTable.upsert {
            it[PlayabilityTable.type] = type.name
            it[PlayabilityTable.tmdbId] = tmdbId
            it[PlayabilityTable.plays] = plays
            it[checkedAt] = clock()
        }
        Unit
    }

    /** Titles to leave out: they did not play when last tested, however long ago, so a retest decides their return. */
    suspend fun hidden(type: MediaType): Set<Int> = ids(
        type = type,
        plays = false,
        after = forgetBefore,
    )

    /** Titles not due another test yet. */
    suspend fun recentlyChecked(type: MediaType): Set<Int> {
        val playing = ids(
            type = type,
            plays = true,
            after = clock() - PLAYS_TTL.inWholeMilliseconds,
        )
        val failing = ids(
            type = type,
            plays = false,
            after = maxOf(forgetBefore, clock() - FAILS_TTL.inWholeMilliseconds),
        )
        return playing + failing
    }

    private suspend fun ids(
        type: MediaType,
        plays: Boolean,
        after: Long,
    ): Set<Int> = database.query {
        PlayabilityTable
            .selectAll()
            .where {
                (PlayabilityTable.type eq type.name) and
                    (PlayabilityTable.plays eq plays) and
                    (PlayabilityTable.checkedAt greater after)
            }
            .map { it[PlayabilityTable.tmdbId] }
            .toSet()
    }
}
