package nzbcast.server.catalog

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import nzbcast.shared.Ratings
import java.util.concurrent.ConcurrentHashMap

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
        val response: OmdbResponse = http.get("https://www.omdbapi.com/") {
            parameter("i", imdbId)
            parameter("apikey", apiKey)
        }.body()
        response
            .toRatings()
            .also { cache[imdbId] = it }
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        NO_RATINGS
    }
}

val NO_RATINGS = Ratings(
    rottenTomatoesPercent = null,
    imdbRating = null,
)
