package nzbcast.server.catalog

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import nzbcast.server.logs.redactedMessage
import nzbcast.shared.Ratings
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Rotten Tomatoes and IMDb scores by IMDb id. OMDb only takes its key as a query parameter. [http] is the server's
 * shared client, which parses JSON whatever its content type, as OMDb answers some errors with text/html.
 */
class OmdbClient(
    private val apiKey: String,
    private val http: HttpClient,
) {
    // ponytail: in memory for the server's life. The TV asks on every focused poster, and the free key allows
    // 1,000 calls a day; persist it if restarts make that a problem.
    private val cache = ConcurrentHashMap<String, Ratings>()

    /** Never fails the caller: missing or unreachable scores come back as nulls. Only answers are cached. */
    suspend fun ratings(imdbId: String): Ratings = cache[imdbId] ?: try {
        val response: OmdbResponse = http.get(OMDB_URL) {
            parameter(
                key = QUERY_IMDB_ID,
                value = imdbId,
            )
            parameter(
                key = QUERY_API_KEY,
                value = apiKey,
            )
        }.body()
        response
            .toRatings()
            .also { cache[imdbId] = it }
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        NO_RATINGS
    }

    /** Checks whether [apiKey] is accepted by OMDb without touching the ratings cache. */
    suspend fun verify(timeout: Duration = VERIFY_TIMEOUT): ConnectionCheck = try {
        val (status, body) = withContext(http.engine.dispatcher) {
            withTimeout(timeout) {
                try {
                    val response = http.get(OMDB_URL) {
                        parameter(
                            key = QUERY_IMDB_ID,
                            value = SAMPLE_IMDB_ID,
                        )
                        parameter(
                            key = QUERY_API_KEY,
                            value = apiKey,
                        )
                    }
                    response.status to response.bodyAsTextSafe()
                } catch (exception: ResponseException) {
                    exception.response.status to exception.response.bodyAsTextSafe()
                }
            }
        }
        val parsed = runCatching { VERIFY_JSON.decodeFromString<OmdbResponse>(body) }.getOrNull()
        if (!status.isSuccess()) {
            val error = parsed?.error?.takeIf { it.isNotBlank() }
            val message = when {
                error != null -> error
                status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden ->
                    "OMDb rejected the API key (HTTP ${status.value})."
                else -> "OMDb returned HTTP ${status.value}."
            }
            return ConnectionCheckFailed(message = message)
        }
        when {
            parsed?.response.equals(
                other = RESPONSE_TRUE,
                ignoreCase = true,
            ) -> ConnectionCheckOk(message = "OMDb API key verified.")
            parsed?.response.equals(
                other = RESPONSE_FALSE,
                ignoreCase = true,
            ) -> ConnectionCheckFailed(message = parsed?.error ?: "OMDb rejected the API key.")
            else -> ConnectionCheckFailed(message = "Unexpected response from OMDb.")
        }
    } catch (_: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        ConnectionCheckFailed(message = "Timed out reaching OMDb after ${timeout.inWholeSeconds}s.")
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        ConnectionCheckFailed(message = "OMDb unreachable: ${exception.redactedMessage()}")
    }

    companion object {
        private const val OMDB_URL = "https://www.omdbapi.com/"
        private const val SAMPLE_IMDB_ID = "tt0111161"
        private const val QUERY_IMDB_ID = "i"
        private const val QUERY_API_KEY = "apikey"
        private const val RESPONSE_TRUE = "True"
        private const val RESPONSE_FALSE = "False"
        val VERIFY_TIMEOUT: Duration = 10.seconds
        private val VERIFY_JSON = Json { ignoreUnknownKeys = true }
    }
}

val NO_RATINGS = Ratings(
    rottenTomatoesPercent = null,
    imdbRating = null,
)
