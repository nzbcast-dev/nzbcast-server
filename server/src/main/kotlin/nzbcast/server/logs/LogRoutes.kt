package nzbcast.server.logs

import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parseHeaderValue
import io.ktor.server.application.ApplicationCall
import io.ktor.server.html.respondHtml
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import nzbcast.server.isSameOrigin
import nzbcast.server.settings.ROUTE_LOGS

internal const val ROUTE_LOGS_DOWNLOAD = "/logs.txt"
internal const val QUERY_AFTER = "after"
internal const val LOGS_FILENAME = "nzbcast-logs.txt"

/**
 * GET /logs: renders an HTML log viewer for browsers, or returns JSON lines (including `?after=<seq>` for polling).
 * GET /logs.txt: downloads all kept lines as a plain text file. DELETE /logs: clears them.
 */
fun Route.logRoutes(logs: LogBuffer) {
    get(ROUTE_LOGS) {
        if (call.wantsHtml()) {
            call.respondHtml { logsPage(logs.after(-1)) }
            return@get
        }
        call.respond(logs.after(call.request.queryParameters[QUERY_AFTER]?.toLongOrNull() ?: -1))
    }
    delete(ROUTE_LOGS) {
        if (!call.isSameOrigin()) return@delete call.respond(HttpStatusCode.Forbidden, "Cross-site request refused")
        logs.clear()
        call.respond(HttpStatusCode.NoContent)
    }
    get(ROUTE_LOGS_DOWNLOAD) {
        call.response.header(
            name = HttpHeaders.ContentDisposition,
            value = ContentDisposition.Attachment
                .withParameter(ContentDisposition.Parameters.FileName, LOGS_FILENAME)
                .toString(),
        )
        call.respondText(
            text = logs.after(-1).joinToString(separator = "") { "${it.time}  ${it.text}\n" },
            contentType = ContentType.Text.Plain,
        )
    }
}

private fun ApplicationCall.wantsHtml(): Boolean {
    if (request.queryParameters[QUERY_AFTER] != null) return false
    val accept = request.headers[HttpHeaders.Accept] ?: return false
    val items = parseHeaderValue(accept)
    val htmlQuality = items
        .filter { it.value.equals(ContentType.Text.Html.toString(), ignoreCase = true) }
        .maxOfOrNull { it.quality }
        ?: 0.0
    if (htmlQuality <= 0.0) return false
    val jsonQuality = items
        .filter { it.value.equals(ContentType.Application.Json.toString(), ignoreCase = true) }
        .maxOfOrNull { it.quality }
        ?: 0.0
    return htmlQuality >= jsonQuality
}
