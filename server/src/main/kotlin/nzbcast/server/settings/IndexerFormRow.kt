package nzbcast.server.settings

/** One indexer card submitted in a settings form or loaded from server.env. */
internal data class IndexerFormRow(
    val slot: Int,
    val sourceSlot: Int? = slot,
    val name: String = "",
    val url: String = "",
    val apiKey: String = "",
    val clearApiKey: Boolean = false,
    val enabled: Boolean = true,
    val timeout: String = "",
)
