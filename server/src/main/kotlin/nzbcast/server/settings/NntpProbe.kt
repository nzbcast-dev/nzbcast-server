package nzbcast.server.settings

/** Probes an NNTP server over TCP/TLS to check reachability and optional credentials. */
fun interface NntpProbe {
    suspend fun test(
        host: String,
        port: Int,
        tls: Boolean,
        username: String?,
        password: String?,
    ): TestResult
}
