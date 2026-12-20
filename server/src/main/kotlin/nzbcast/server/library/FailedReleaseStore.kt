package nzbcast.server.library

import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert

internal const val DEFAULT_FAILURE_TTL_MILLIS = 14L * 24 * 60 * 60 * 1000

/**
 * Releases that failed to play, kept so they rank last next time. Failures from before [forgetBefore] (epoch
 * milliseconds) or older than [maxAgeMillis] no longer count: a new Usenet provider, block account, or repost may
 * now work.
 */
class FailedReleaseStore(
    private val database: Database,
    private val forgetBefore: Long = 0,
    private val maxAgeMillis: Long = DEFAULT_FAILURE_TTL_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun all(): Set<String> = database.query {
        val cutoff = effectiveCutoff()
        FailedReleaseTable
            .selectAll()
            .where { FailedReleaseTable.failedAt greater cutoff }
            .map { it[FailedReleaseTable.guid] }
            .toSet()
    }

    suspend fun count(): Long = database.query {
        val cutoff = effectiveCutoff()
        FailedReleaseTable
            .selectAll()
            .where { FailedReleaseTable.failedAt greater cutoff }
            .count()
    }

    suspend fun markFailed(guid: String) = database.query {
        FailedReleaseTable.upsert {
            it[FailedReleaseTable.guid] = guid
            it[failedAt] = clock()
        }
        Unit
    }

    suspend fun clearAll() = database.query {
        FailedReleaseTable.deleteAll()
        Unit
    }

    private fun effectiveCutoff(): Long = maxOf(forgetBefore, clock() - maxAgeMillis)
}
