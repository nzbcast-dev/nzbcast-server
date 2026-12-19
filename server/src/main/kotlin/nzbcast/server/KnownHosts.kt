package nzbcast.server

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import java.net.InetAddress
import kotlin.io.path.Path
import kotlin.io.path.readText

/**
 * Refuses requests whose Host header names something other than this server: an IP address, localhost, the
 * machine's name with or without .local, or one of [extraNames]. A web page whose own name is made to point at the
 * server (DNS rebinding) would otherwise reach it from a browser on the LAN, and pass the same-origin checks.
 */
internal fun Application.knownHostsOnly(extraNames: List<String>) {
    val names = machineNames() + "localhost" + extraNames
    install(
        createApplicationPlugin("KnownHostsOnly") {
            onCall { call ->
                if (isKnownHost(host = call.request.headers[HttpHeaders.Host], names = names)) return@onCall
                call.respondText(
                    text = "Unknown host name. To reach the server by this name, add it to NZBCAST_HOSTNAMES.",
                    status = HttpStatusCode.Forbidden,
                )
            }
        },
    )
}

/**
 * True when [host], a Host header with or without its port, is an IP address or one of [names]. Browsers always send
 * one, so a request without it is no browser's.
 */
internal fun isKnownHost(
    host: String?,
    names: Set<String>,
): Boolean {
    val name = host?.trim()?.lowercase() ?: return true
    if (IPV6_HOST.matches(name)) return true
    val bare = name.substringBefore(':').trimEnd('.')
    return IPV4.matches(bare) || bare in names
}

/** The machine's name, as Avahi publishes it with .local; none when it cannot be read. */
private fun machineNames(): Set<String> {
    // Linux has it without a DNS lookup; elsewhere, as on a Mac while developing, Java looks it up.
    val name = runCatching { Path("/proc/sys/kernel/hostname").readText() }
        .recoverCatching { InetAddress.getLocalHost().hostName }
        .getOrNull()
        ?.trim()
        ?.lowercase()
        ?.takeIf { it.isNotEmpty() }
        ?: return emptySet()
    val short = name.substringBefore('.')
    return setOf(name, short, "$short.local")
}

private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

/** An IPv6 address in brackets, as a Host header has it, with an optional zone and port. */
private val IPV6_HOST = Regex("""\[[0-9a-f:.]+(%[0-9a-z._-]+)?](:\d+)?""")
