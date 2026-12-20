package nzbcast.server.catalog

/** Successful reachability and credential check against a metadata service. */
data class ConnectionCheckOk(
    override val message: String,
    override val detail: String? = null,
) : ConnectionCheck
