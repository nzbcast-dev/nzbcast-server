package nzbcast.server

/** One Newznab indexer: its API address and key. */
data class IndexerSettings(
    val url: String,
    val apiKey: String,
)
