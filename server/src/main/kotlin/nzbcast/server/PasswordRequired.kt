package nzbcast.server

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.http.encodeURLParameter
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingResolveContext
import nzbcast.server.settings.ROUTE_SIGNIN
import nzbcast.server.settings.THEN

/** The cookie the sign-in page sets, holding the token [Access.signIn] gave. */
const val SESSION_COOKIE = "nzbcast_session"
private const val PLUGIN_NAME = "PasswordRequired"
private const val BASIC_AUTH_CHALLENGE = "Basic realm=\"NzbCast\", charset=\"UTF-8\""

/**
 * The routes [build] adds ask for the password, and refuse everyone until one is set. A browser opening a page is
 * sent to the sign-in page; anything else, like curl, gets an HTTP Basic login (any user name). Other routes are
 * untouched.
 */
fun Route.passwordRequired(
    access: Access,
    build: Route.() -> Unit,
): Route {
    val gated = createChild(PasswordRequiredSelector)
    gated.install(
        createRouteScopedPlugin(PLUGIN_NAME) {
            onCall { call ->
                if (!access.isPasswordSet) {
                    return@onCall call.respondText(
                        text = "Set a password on the settings page first.",
                        status = HttpStatusCode.Forbidden,
                    )
                }
                if (access.isSignedIn(call.request.cookies[SESSION_COOKIE])) return@onCall
                if (access.acceptsBasicLogin(call.request.headers[HttpHeaders.Authorization])) return@onCall
                val wantsPage = call.request.headers[HttpHeaders.Accept]
                    .orEmpty()
                    .contains(ContentType.Text.Html.toString())
                if (wantsPage) {
                    return@onCall call.respondRedirect("$ROUTE_SIGNIN?$THEN=${call.request.uri.encodeURLParameter()}")
                }
                call.response.header(HttpHeaders.WWWAuthenticate, BASIC_AUTH_CHALLENGE)
                call.respond(HttpStatusCode.Unauthorized)
            }
        },
    )
    gated.build()
    return gated
}

/** Matches whatever its parent does, so it only groups the routes under it. */
private object PasswordRequiredSelector : RouteSelector() {
    override suspend fun evaluate(
        context: RoutingResolveContext,
        segmentIndex: Int,
    ): RouteSelectorEvaluation = RouteSelectorEvaluation.Transparent

    override fun toString() = "(password required)"
}
