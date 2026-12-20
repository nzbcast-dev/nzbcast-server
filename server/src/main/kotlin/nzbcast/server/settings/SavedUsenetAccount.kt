package nzbcast.server.settings

import kotlinx.serialization.Serializable

/** Saved NNTP account reference whose stored password should be reused during a connection test. */
@Serializable
internal sealed interface SavedUsenetAccount
