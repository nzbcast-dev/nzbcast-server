package nzbcast.server.settings

import kotlinx.serialization.Serializable

/** Payload for testing a Newznab indexer URL and API key. */
@Serializable
data class IndexerTestRequest(
    val url: String = "",
    val apiKey: String? = null,
    val savedSlot: Int? = null,
    val timeoutSeconds: Int? = null,
)
