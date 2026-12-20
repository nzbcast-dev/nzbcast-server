package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import nzbcast.server.catalog.ConnectionCheck
import nzbcast.server.catalog.ConnectionCheckFailed
import nzbcast.server.catalog.ConnectionCheckOk
import nzbcast.server.catalog.OmdbClient
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.sources.NewznabClient
import nzbcast.shared.IndexerStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_INDEXER_TEST_TIMEOUT_SECONDS = 10
private const val MAX_INDEXER_TEST_TIMEOUT_SECONDS = 15
private val INDEXER_TIMEOUT_BUFFER = 250.milliseconds
internal const val MAX_TEST_DETAIL_LENGTH = 500

internal suspend fun handleTmdbTest(
    request: TmdbTestRequest,
    saved: Map<String, String>,
    http: HttpClient,
    timeout: Duration = TmdbClient.VERIFY_TIMEOUT,
): Pair<HttpStatusCode, TestResult> {
    if (request.token.hasLineBreak()) {
        return badTestRequest("TMDB token must not contain line breaks.")
    }
    val resolved = resolveSavedSecret(
        typed = request.token,
        useSaved = request.useSaved,
        savedValue = saved[KEY_TMDB_READ_TOKEN],
    ) ?: return badTestRequest("Enter a TMDB read access token first.")

    val startNanos = System.nanoTime()
    val check = TmdbClient.verify(
        http = http,
        readToken = resolved,
        timeout = timeout,
    )
    return okCheckResult(
        check = check,
        secret = resolved,
        latencyMilliseconds = startNanos.elapsedMilliseconds(),
    )
}

internal suspend fun handleOmdbTest(
    request: OmdbTestRequest,
    saved: Map<String, String>,
    http: HttpClient,
    timeout: Duration = OmdbClient.VERIFY_TIMEOUT,
): Pair<HttpStatusCode, TestResult> {
    if (request.apiKey.hasLineBreak()) {
        return badTestRequest("OMDb API key must not contain line breaks.")
    }
    val resolved = resolveSavedSecret(
        typed = request.apiKey,
        useSaved = request.useSaved,
        savedValue = saved[KEY_OMDB_API_KEY],
    ) ?: return badTestRequest("Enter an OMDb API key first.")

    val startNanos = System.nanoTime()
    val check = OmdbClient(
        apiKey = resolved,
        http = http,
    ).verify(timeout = timeout)
    return okCheckResult(
        check = check,
        secret = resolved,
        latencyMilliseconds = startNanos.elapsedMilliseconds(),
    )
}

internal suspend fun handleIndexerTest(
    request: IndexerTestRequest,
    saved: Map<String, String>,
    http: HttpClient,
): Pair<HttpStatusCode, TestResult> {
    if (request.url.hasLineBreak() || request.apiKey.hasLineBreak()) {
        return badTestRequest("Indexer URL and API key must not contain line breaks.")
    }
    val trimmedUrl = request.url.trim()
    if (trimmedUrl.isEmpty() || !trimmedUrl.isValidHttpUrl()) {
        return badTestRequest("Enter a valid http:// or https:// URL.")
    }
    val requestedTimeout = request.timeoutSeconds
    if (requestedTimeout != null && requestedTimeout !in MIN_INDEXER_TIMEOUT_SECONDS..MAX_INDEXER_TIMEOUT_SECONDS) {
        return badTestRequest(
            "Timeout must be between $MIN_INDEXER_TIMEOUT_SECONDS and $MAX_INDEXER_TIMEOUT_SECONDS seconds.",
        )
    }

    val resolvedKey = resolveIndexerKey(
        typedKey = request.apiKey,
        savedSlot = request.savedSlot,
        submittedUrl = trimmedUrl,
        saved = saved,
    ) ?: return badTestRequest("Enter an API key for this indexer URL.")

    val timeout = (requestedTimeout ?: DEFAULT_INDEXER_TEST_TIMEOUT_SECONDS)
        .coerceAtMost(MAX_INDEXER_TEST_TIMEOUT_SECONDS)
        .seconds
    val startNanos = System.nanoTime()

    return try {
        val status = withContext(http.engine.dispatcher) {
            withTimeout(timeout + INDEXER_TIMEOUT_BUFFER) {
                NewznabClient(
                    http = http,
                    baseUrl = trimmedUrl,
                    apiKey = resolvedKey,
                    timeout = timeout,
                ).status()
            }
        }
        val latencyMilliseconds = startNanos.elapsedMilliseconds()
        when (status) {
            is IndexerStatus.Working -> {
                val safeName = status.name
                    .sanitizeSecrets(resolvedKey)
                    .take(MAX_TEST_DETAIL_LENGTH)
                okTestResult(
                    TestResult.passed(
                        message = "Connected to $safeName. API key works.",
                        latencyMilliseconds = latencyMilliseconds,
                        detail = safeName.takeIf { it.isNotBlank() },
                    ),
                )
            }
            is IndexerStatus.Failed -> okTestResult(
                TestResult.failed(
                    message = status.reason.sanitizeSecrets(resolvedKey),
                    latencyMilliseconds = latencyMilliseconds,
                ),
            )
        }
    } catch (_: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        okTestResult(
            TestResult.failed(
                message = "Timed out reaching indexer after ${timeout.inWholeSeconds}s.",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            ),
        )
    } catch (exception: CancellationException) {
        throw exception
    }
}

internal suspend fun handleUsenetTest(
    request: UsenetTestRequest,
    saved: Map<String, String>,
    nntpProbe: NntpProbe,
): Pair<HttpStatusCode, TestResult> {
    if (request.host.hasLineBreak() || request.username.hasLineBreak() || request.password.hasLineBreak()) {
        return badTestRequest("Host, username, and password must not contain line breaks.")
    }
    val trimmedHost = request.host.trim()
    if (trimmedHost.isEmpty() || !trimmedHost.isValidHostOrIp()) {
        return badTestRequest("Enter a valid hostname or IP without a port or scheme.")
    }
    val resolvedPort = request.port ?: DEFAULT_USENET_PORT
    if (resolvedPort !in MIN_PORT..MAX_PORT) {
        return badTestRequest("Port must be a whole number from $MIN_PORT to $MAX_PORT.")
    }
    val resolvedTls = request.tls ?: (resolvedPort != PLAIN_NNTP_PORT)
    val cleanUsername = request.username?.clean()?.takeIf { it.isNotEmpty() }
    val resolvedPassword = resolveUsenetPassword(
        request = request,
        submittedHost = trimmedHost,
        saved = saved,
    )

    val result = nntpProbe.test(
        host = trimmedHost,
        port = resolvedPort,
        tls = resolvedTls,
        username = cleanUsername,
        password = resolvedPassword,
    )
    return okTestResult(
        result.copy(
            message = result.message.sanitizeSecrets(resolvedPassword),
            detail = result.detail.sanitizeDetail(resolvedPassword),
        ),
    )
}

private fun okCheckResult(
    check: ConnectionCheck,
    secret: String,
    latencyMilliseconds: Long,
): Pair<HttpStatusCode, TestResult> = when (check) {
    is ConnectionCheckOk -> okTestResult(
        TestResult.passed(
            message = check.message.sanitizeSecrets(secret),
            latencyMilliseconds = latencyMilliseconds,
            detail = check.detail.sanitizeDetail(secret),
        ),
    )
    is ConnectionCheckFailed -> okTestResult(
        TestResult.failed(
            message = check.message.sanitizeSecrets(secret),
            latencyMilliseconds = latencyMilliseconds,
            detail = check.detail.sanitizeDetail(secret),
        ),
    )
}

private fun resolveSavedSecret(
    typed: String?,
    useSaved: Boolean,
    savedValue: String?,
): String? {
    val cleanTyped = typed?.clean()?.takeIf { it.isNotEmpty() }
    if (cleanTyped != null) return cleanTyped
    if (!useSaved) return null
    return savedValue?.clean()?.takeIf { it.isNotEmpty() }
}

private fun resolveIndexerKey(
    typedKey: String?,
    savedSlot: Int?,
    submittedUrl: String,
    saved: Map<String, String>,
): String? {
    val cleanTyped = typedKey?.clean()?.takeIf { it.isNotEmpty() }
    if (cleanTyped != null) return cleanTyped
    val slot = savedSlot?.takeIf { it >= 1 } ?: return null
    val savedUrl = saved[
        indexerKey(
            slot = slot,
            suffix = SUFFIX_URL,
        ),
    ]?.trim() ?: return null
    if (savedUrl != submittedUrl) return null
    return saved[
        indexerKey(
            slot = slot,
            suffix = SUFFIX_API_KEY,
        ),
    ]?.clean()?.takeIf { it.isNotEmpty() }
}

private fun resolveUsenetPassword(
    request: UsenetTestRequest,
    submittedHost: String,
    saved: Map<String, String>,
): String? {
    val cleanTyped = request.password?.clean()?.takeIf { it.isNotEmpty() }
    if (cleanTyped != null) return cleanTyped
    return when (val savedAccount = request.savedAccount()) {
        is SavedPrimaryUsenetAccount -> {
            val savedHost = saved[KEY_USENET_HOST]?.trim() ?: return null
            if (savedHost != submittedHost) return null
            saved[KEY_USENET_PASS]?.clean()?.takeIf { it.isNotEmpty() }
        }
        is SavedBlockUsenetAccount -> {
            val slot = savedAccount.slot.takeIf { it >= 1 } ?: return null
            val savedHost = saved[
                blockKey(
                    slot = slot,
                    suffix = SUFFIX_HOST,
                ),
            ]?.trim() ?: return null
            if (savedHost != submittedHost) return null
            saved[
                blockKey(
                    slot = slot,
                    suffix = SUFFIX_PASS,
                ),
            ]?.clean()?.takeIf { it.isNotEmpty() }
        }
        null -> null
    }
}

private fun String?.sanitizeDetail(vararg secrets: String?): String? = this
    ?.sanitizeSecrets(*secrets)
    ?.trim()
    ?.take(MAX_TEST_DETAIL_LENGTH)
    ?.takeIf { it.isNotEmpty() }

private fun okTestResult(result: TestResult): Pair<HttpStatusCode, TestResult> =
    HttpStatusCode.OK to result

private fun badTestRequest(message: String): Pair<HttpStatusCode, TestResult> =
    HttpStatusCode.BadRequest to TestResult.failed(message = message)
