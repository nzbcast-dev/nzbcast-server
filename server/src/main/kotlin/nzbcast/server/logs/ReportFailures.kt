package nzbcast.server.logs

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.defaultExceptionStatusCode
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.response.respond
import kotlinx.coroutines.CancellationException

/** Prints each request that fails on the server's side, with its stack trace, so it reaches the log. */
fun Application.reportFailures() {
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            // A request ended by its client or by the server stopping, as a long poll is: nothing went wrong.
            if (cause is CancellationException) throw cause
            // Ktor's own answers stay, such as 400 for a body that does not parse; only server faults are logged.
            val status = defaultExceptionStatusCode(cause) ?: HttpStatusCode.InternalServerError
            if (status == HttpStatusCode.InternalServerError) {
                System.err.println("${call.request.httpMethod.value} ${call.request.uri} failed")
                cause.printStackTrace()
            }
            // A stream may already be under way, with its status sent.
            if (!call.response.isCommitted) call.respond(status, status.description)
        }
    }
}
