package nzbcast.server.settings

import kotlinx.serialization.Serializable

@Serializable
internal data class ResetFailedResult(
    val failedCount: Long,
    val unavailableCount: Long,
)
