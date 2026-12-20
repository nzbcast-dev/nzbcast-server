package nzbcast.shared

import kotlinx.serialization.Serializable

/** Whether an indexer answers searches with its key, for the settings form. */
@Serializable
sealed interface IndexerStatus {
    /** [name] is the indexer's own, from its capabilities (for example "Example Indexer"). */
    @Serializable
    data class Working(val name: String) : IndexerStatus

    @Serializable
    data class Failed(val reason: String) : IndexerStatus
}
