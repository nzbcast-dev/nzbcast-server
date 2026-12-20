package nzbcast.server.settings

/** One Usenet block-server card submitted in a settings form or loaded from server.env. */
internal data class BlockFormRow(
    val slot: Int,
    val sourceSlot: Int? = slot,
    val host: String = "",
    val port: String = "",
    val tls: Boolean = true,
    val username: String = "",
    val password: String = "",
    val clearPassword: Boolean = false,
    val connections: String = "",
    val enabled: Boolean = true,
)
