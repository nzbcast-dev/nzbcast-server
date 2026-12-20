package nzbcast.server.settings

import kotlinx.serialization.Serializable

/** Payload for testing an OMDb API key. */
@Serializable
data class OmdbTestRequest(
    val apiKey: String? = null,
    val useSaved: Boolean = false,
)
