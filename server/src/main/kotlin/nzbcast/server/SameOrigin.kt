package nzbcast.server

import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall

/** False when a page on another site posted this from a browser on the LAN; only our own pages may. */
internal fun ApplicationCall.isSameOrigin(): Boolean {
    val origin = request.headers[HttpHeaders.Origin] ?: return true
    return origin.substringAfter("://") == request.headers[HttpHeaders.Host]
}
