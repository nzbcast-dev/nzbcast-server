package nzbcast.server.catalog

/** Failed reachability or credential check against a metadata service. */
data class ConnectionCheckFailed(
    override val message: String,
    override val detail: String? = null,
) : ConnectionCheck
