package nzbcast.server.library

import org.jetbrains.exposed.v1.core.Table

/**
 * Releases that will never play, by indexer guid, so they rank last and are skipped even after a restart: articles
 * missing, no video, packed so they cannot stream, incomplete, or stopped mid-play.
 */
object FailedReleaseTable : Table("failed_release") {
    val guid = varchar("guid", 512)
    val failedAt = long("failed_at")

    override val primaryKey = PrimaryKey(guid)
}
