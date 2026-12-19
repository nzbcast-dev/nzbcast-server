package nzbcast.server.settings

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.html.respondHtml
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.html.FlowContent
import kotlinx.html.FormMethod
import kotlinx.html.HTML
import kotlinx.html.body
import kotlinx.html.div
import kotlinx.html.footer
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.id
import kotlinx.html.label
import kotlinx.html.lang
import kotlinx.html.meta
import kotlinx.html.p
import kotlinx.html.passwordInput
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.style
import kotlinx.html.submitInput
import kotlinx.html.textInput
import kotlinx.html.title
import kotlinx.html.unsafe
import nzbcast.server.isSameOrigin
import java.nio.file.Path

/**
 * The settings page before a password is set: it asks for one and nothing else, so nobody on the network sees the
 * settings or uses the server without it. Saving writes NZBCAST_PASSWORD to [environmentFile], then [restart]s.
 */
fun Route.passwordSetupRoutes(
    environmentFile: Path,
    restart: () -> Unit,
) {
    get("/settings") {
        call.respondHtml {
            passwordSetupPage(
                problem = null,
                saved = false,
            )
        }
    }
    post("/settings") {
        // Whoever sets the password first owns the server, so a page on another site must not get to: this asks
        // for the Origin header every browser sends with a form, and that it is this server's own.
        val fromOurPage = call.request.headers[HttpHeaders.Origin] != null && call.isSameOrigin()
        if (!fromOurPage) return@post call.respond(HttpStatusCode.Forbidden, "Cross-site request refused")
        val form = call.receiveParameters()
        val password = form[PASSWORD]?.clean().orEmpty()
        val problem = when {
            password.isEmpty() -> "Enter a password."
            password != form[CONFIRMATION]?.clean() -> "The two passwords don't match."
            else -> null
        }
        if (problem != null) {
            return@post call.respondHtml(HttpStatusCode.BadRequest) {
                passwordSetupPage(
                    problem = problem,
                    saved = false,
                )
            }
        }
        writeEnvironment(
            file = environmentFile,
            values = mapOf(PASSWORD to password),
        )
        call.respondHtml {
            passwordSetupPage(
                problem = null,
                saved = true,
            )
        }
        restart()
    }
}

private const val PASSWORD = "NZBCAST_PASSWORD"

private const val CONFIRMATION = "confirmation"

private fun HTML.passwordSetupPage(
    problem: String?,
    saved: Boolean,
) {
    lang = "en"
    head {
        meta(charset = "utf-8")
        meta(
            name = "viewport",
            content = "width=device-width, initial-scale=1",
        )
        title("NzbCast settings")
        style { unsafe { raw(SETTINGS_STYLE) } }
    }
    body {
        header {
            h1 { +"NzbCast settings" }
            p("muted") {
                +"Set a password first. This page, the logs and apps signing in ask for it, with any user name. "
                +"Until it is set, nothing else on the server works."
            }
        }
        if (saved) {
            p("saved") { +"Saved. The server is restarting; reload this page in a few seconds and sign in with it." }
            return@body
        }
        form(method = FormMethod.post) {
            div("sections") {
                section {
                    h2 { +"Password" }
                    problem?.let { p("status failed") { +it } }
                    div("fields") {
                        // Not read: it's there so a password manager saves a whole login for the sign-in page.
                        label {
                            htmlFor = "username"
                            span("label") { +"User name" }
                            textInput(name = "username") {
                                id = "username"
                                value = "nzbcast"
                                attributes["autocomplete"] = "username"
                            }
                        }
                        passwordField(
                            name = PASSWORD,
                            label = "Password",
                        )
                        passwordField(
                            name = CONFIRMATION,
                            label = "Password again",
                        )
                    }
                }
            }
            footer { submitInput { value = "Save and restart" } }
        }
    }
}

private fun FlowContent.passwordField(
    name: String,
    label: String,
) {
    label {
        htmlFor = name
        span("label") { +label }
        passwordInput(name = name) {
            id = name
            attributes["autocomplete"] = "new-password"
            required = true
        }
    }
}
