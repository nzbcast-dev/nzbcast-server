package nzbcast.server.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Payload for testing a primary or block Usenet NNTP server. */
@Serializable
internal data class UsenetTestRequest(
    val host: String = "",
    val port: Int? = null,
    val tls: Boolean? = null,
    val username: String? = null,
    val password: String? = null,
    @SerialName("savedAccount")
    val wireSavedAccount: SavedUsenetAccount? = null,
    val savedKind: String? = null,
    val savedSlot: Int? = null,
) {
    fun savedAccount(): SavedUsenetAccount? {
        if (wireSavedAccount != null) return wireSavedAccount
        return when (savedKind) {
            SAVED_KIND_PRIMARY -> SavedPrimaryUsenetAccount
            SAVED_KIND_BLOCK -> savedSlot?.let(::SavedBlockUsenetAccount)
            else -> null
        }
    }

    companion object {
        const val SAVED_KIND_PRIMARY = "primary"
        const val SAVED_KIND_BLOCK = "block"
    }
}
