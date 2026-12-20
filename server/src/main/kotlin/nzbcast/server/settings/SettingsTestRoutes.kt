package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import nzbcast.server.Settings
import nzbcast.server.isSameOrigin
import org.koin.ktor.ext.getKoin
import org.koin.ktor.ext.inject

internal const val PATH_TEST_TMDB = "/settings/test/tmdb"
internal const val PATH_TEST_OMDB = "/settings/test/omdb"
internal const val PATH_TEST_INDEXER = "/settings/test/indexer"
internal const val PATH_TEST_USENET = "/settings/test/usenet"
private const val CROSS_SITE_MESSAGE = "Cross-site request refused."
private const val INVALID_JSON_MESSAGE = "Invalid JSON request body."
private val TEST_REQUEST_JSON = Json { ignoreUnknownKeys = true }

/** Live connection and credential test routes mounted inside password protection. */
fun Route.settingsTestRoutes(settings: Settings) {
    val http by inject<HttpClient>()
    val nntpProbe by lazy { getKoin().getOrNull<NntpProbe>() ?: SocketNntpProbe() }

    postSettingsTest<TmdbTestRequest>(
        path = PATH_TEST_TMDB,
        settings = settings,
    ) { request, saved ->
        handleTmdbTest(
            request = request,
            saved = saved,
            http = http,
        )
    }

    postSettingsTest<OmdbTestRequest>(
        path = PATH_TEST_OMDB,
        settings = settings,
    ) { request, saved ->
        handleOmdbTest(
            request = request,
            saved = saved,
            http = http,
        )
    }

    postSettingsTest<IndexerTestRequest>(
        path = PATH_TEST_INDEXER,
        settings = settings,
    ) { request, saved ->
        handleIndexerTest(
            request = request,
            saved = saved,
            http = http,
        )
    }

    postSettingsTest<UsenetTestRequest>(
        path = PATH_TEST_USENET,
        settings = settings,
    ) { request, saved ->
        handleUsenetTest(
            request = request,
            saved = saved,
            nntpProbe = nntpProbe,
        )
    }
}

private inline fun <reified Request : Any> Route.postSettingsTest(
    path: String,
    settings: Settings,
    crossinline handler: suspend (Request, Map<String, String>) -> Pair<HttpStatusCode, TestResult>,
) {
    post(path) {
        if (!call.isSameOrigin()) {
            return@post call.respond(
                status = HttpStatusCode.Forbidden,
                message = TestResult.failed(message = CROSS_SITE_MESSAGE),
            )
        }
        val request = call.receiveJsonOrNull<Request>()
            ?: return@post call.respond(
                status = HttpStatusCode.BadRequest,
                message = TestResult.failed(message = INVALID_JSON_MESSAGE),
            )
        val saved = readEnvironment(settings.environmentFile)
        val (status, result) = handler(
            request,
            saved,
        )
        call.respond(
            status = status,
            message = result,
        )
    }
}

private suspend inline fun <reified T> ApplicationCall.receiveJsonOrNull(): T? = try {
    val body = receiveText()
    if (body.isBlank()) null else TEST_REQUEST_JSON.decodeFromString<T>(body)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
