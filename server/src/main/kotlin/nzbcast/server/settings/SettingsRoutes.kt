package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.html.respondHtml
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nzbcast.server.Settings
import nzbcast.server.isSameOrigin
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.UnavailableStore
import nzbcast.server.parseEnabled
import nzbcast.server.sources.NewznabClient
import nzbcast.shared.IndexerStatus
import org.koin.ktor.ext.getKoin
import org.koin.ktor.ext.inject
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds

private val INDEXER_CHECK_TIMEOUT = 10.seconds
internal const val ROUTE_SETTINGS = "/settings"
internal const val ROUTE_SETTINGS_SAVED = "/settings?saved=1"
internal const val ROUTE_RESET_FAILED = "/settings/reset-failed"
internal const val ROUTE_LOGS = "/logs"
internal const val ROUTE_HEALTH = "/health"
private const val QUERY_SAVED = "saved"

/**
 * A sectioned web form on the LAN for the server's keys and addresses. Saving validates inputs, rewrites server.env,
 * and calls [restart] so the new values take effect.
 */
fun Route.settingsRoutes(
    settings: Settings,
    restart: () -> Unit = ::restartSoon,
) {
    // Resolved on first request, so the server starts (and /health answers) before it is configured.
    val http by inject<HttpClient>()

    suspend fun failedReleaseCount(): Long = getKoin().getOrNull<FailedReleaseStore>()?.count() ?: 0L

    suspend fun unavailableTitleCount(): Long = getKoin().getOrNull<UnavailableStore>()?.count() ?: 0L

    get(ROUTE_SETTINGS) {
        val savedValues = readEnvironment(settings.environmentFile)
        val savedBanner = call.request.queryParameters[QUERY_SAVED] == FLAG_TRUE
        val status = if (savedBanner) null else http.indexerStatus(savedValues)
        val failedCount = failedReleaseCount()
        val unavailableCount = unavailableTitleCount()
        call.respondHtml {
            settingsPage(
                savedValues = savedValues,
                submittedForm = null,
                indexers = SettingsValidator.indexerRowsFromEnvironment(savedValues),
                blocks = SettingsValidator.blockRowsFromEnvironment(savedValues),
                validation = null,
                savedBanner = savedBanner,
                indexerStatus = status,
                missing = settings.missing,
                hasPassword = !settings.password.isNullOrBlank(),
                failedReleaseCount = failedCount,
                unavailableTitleCount = unavailableCount,
            )
        }
    }

    post(ROUTE_RESET_FAILED) {
        if (!call.isSameOrigin()) {
            return@post call.respond(
                status = HttpStatusCode.Forbidden,
                message = "Cross-site request refused",
            )
        }
        getKoin().getOrNull<FailedReleaseStore>()?.clearAll()
        getKoin().getOrNull<UnavailableStore>()?.clearAll()
        call.respond(
            ResetFailedResult(
                failedCount = failedReleaseCount(),
                unavailableCount = unavailableTitleCount(),
            ),
        )
    }

    post(ROUTE_SETTINGS) {
        if (!call.isSameOrigin()) {
            return@post call.respond(
                status = HttpStatusCode.Forbidden,
                message = "Cross-site request refused",
            )
        }
        val savedValues = readEnvironment(settings.environmentFile)
        val form = call.receiveParameters()
        val validation = SettingsValidator.validate(
            form = form,
            saved = savedValues,
        )
        if (!validation.isValid) {
            val failedCount = failedReleaseCount()
            val unavailableCount = unavailableTitleCount()
            return@post call.respondHtml(HttpStatusCode.BadRequest) {
                settingsPage(
                    savedValues = savedValues,
                    submittedForm = form,
                    indexers = validation.indexers,
                    blocks = validation.blocks,
                    validation = validation,
                    savedBanner = false,
                    indexerStatus = null,
                    missing = settings.missing,
                    hasPassword = !settings.password.isNullOrBlank(),
                    failedReleaseCount = failedCount,
                    unavailableTitleCount = unavailableCount,
                )
            }
        }

        val updated = SettingsValidator.applySettingsForm(
            form = form,
            saved = savedValues,
        )
        writeEnvironment(
            file = settings.environmentFile,
            values = updated,
            removed = savedValues.keys - updated.keys,
        )
        restart()
        call.respondRedirect(ROUTE_SETTINGS_SAVED)
    }
}

/**
 * server.env's [saved] values with the [form]'s changes. A blank key or password keeps the saved one, but only while
 * the address it was saved for stays the same: it is never sent to another server.
 */
internal fun changedSettings(
    form: Parameters,
    saved: Map<String, String>,
): Map<String, String> = SettingsValidator.changedSettings(
    form = form,
    saved = saved,
)

/** Whether the saved primary indexer answers with its key; null if disabled or until URL and key are set. */
private suspend fun HttpClient.indexerStatus(values: Map<String, String>): IndexerStatus? {
    val enabledKey = indexerKey(
        slot = 1,
        suffix = SUFFIX_ENABLED,
    )
    if (!values[enabledKey].parseEnabled()) return null
    val urlKey = indexerKey(
        slot = 1,
        suffix = SUFFIX_URL,
    )
    val apiKeyName = indexerKey(
        slot = 1,
        suffix = SUFFIX_API_KEY,
    )
    val url = values[urlKey]
    val apiKey = values[apiKeyName]
    if (url.isNullOrBlank() || apiKey.isNullOrBlank()) return null
    return withTimeoutOrNull(INDEXER_CHECK_TIMEOUT) {
        NewznabClient(
            http = this@indexerStatus,
            baseUrl = url.trim(),
            apiKey = apiKey.trim(),
        ).status()
    } ?: IndexerStatus.Failed("No answer in ${INDEXER_CHECK_TIMEOUT.inWholeSeconds} seconds")
}

/** Exits a moment after the response leaves; fallback when no in-process reload callback is wired. */
internal fun restartSoon() {
    CoroutineScope(Dispatchers.Default).launch {
        delay(1.seconds)
        exitProcess(0)
    }
}
