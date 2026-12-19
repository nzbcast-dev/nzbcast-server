package nzbcast.server.library

import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert

/**
 * Releases that failed to play, kept so they rank last next time. Failures from before [forgetBefore] (epoch
 * milliseconds) no longer count: a new Usenet provider or block account may have what the old one lost.
 */
class FailedReleaseStore(
    private val database: Database,
    private val forgetBefore: Long = 0,
) {
    suspend fun all(): Set<String> = database.query {
        FailedReleaseTable
            .selectAll()
            .where { FailedReleaseTable.failedAt greater forgetBefore }
            .map { it[FailedReleaseTable.guid] }
            .toSet()
    }

    suspend fun markFailed(guid: String) = database.query {
        FailedReleaseTable.upsert {
            it[FailedReleaseTable.guid] = guid
            it[failedAt] = System.currentTimeMillis()
        }
        Unit
    }
}
