package nzbcast.server.catalog

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import nzbcast.server.logs.redactedMessage
import nzbcast.shared.MediaType
import java.io.Closeable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Fetched with a title's detail in the same call: the IMDb id for ratings, and titles for "More like this". */
private const val DETAIL_EXTRAS = "external_ids,recommendations,images"

class TmdbClient(private val http: HttpClient) : Closeable {
    /** This week's trending titles worldwide, 20 to a page. */
    suspend fun trending(
        type: MediaType,
        page: Int,
    ): TmdbPage = http.get("trending/${type.path}/week") {
        parameter(
            key = PARAM_PAGE,
            value = page,
        )
    }.body()

    suspend fun watchProviders(
        type: MediaType,
        id: Int,
    ): TmdbWatchProviders = http.get("${type.path}/$id/watch/providers").body()

    suspend fun movieGenres(): TmdbGenreList = http.get("genre/movie/list").body()

    suspend fun showGenres(): TmdbGenreList = http.get("genre/tv/list").body()

    suspend fun discoverMovies(genreIds: List<Int>): TmdbPage = http.get("discover/movie") {
        discoverParameters(genreIds)
    }.body()

    suspend fun discoverShows(genreIds: List<Int>): TmdbPage = http.get("discover/tv") {
        discoverParameters(genreIds)
    }.body()


    suspend fun search(query: String): TmdbPage = http.get("search/multi") {
        parameter(
            key = PARAM_QUERY,
            value = query,
        )
    }.body()

    suspend fun movie(id: Int): TmdbDetail = http.get("movie/$id") { detailExtras() }.body()

    suspend fun season(
        showId: Int,
        season: Int,
    ): TmdbSeasonDetail = http.get("tv/$showId/season/$season").body()

    suspend fun show(id: Int): TmdbDetail = http.get("tv/$id") { detailExtras() }.body()

    suspend fun episodeGroups(showId: Int): TmdbEpisodeGroups = http.get("tv/$showId/episode_groups").body()

    suspend fun episodeGroup(id: String): TmdbEpisodeGroup = http.get("tv/episode_group/$id").body()

    override fun close() {
        http.close()
    }

    companion object {
        private const val AUTH_URL = "https://api.themoviedb.org/3/authentication"
        private const val BASE_URL = "https://api.themoviedb.org/3/"
        private const val BEARER_PREFIX = "Bearer "
        private const val PARAM_QUERY = "query"
        val VERIFY_TIMEOUT: Duration = 10.seconds

        suspend fun verify(
            http: HttpClient,
            readToken: String,
            timeout: Duration = VERIFY_TIMEOUT,
        ): ConnectionCheck = try {
            val (status, body) = withContext(http.engine.dispatcher) {
                withTimeout(timeout) {
                    try {
                        val response = http.get(AUTH_URL) {
                            header(
                                key = HttpHeaders.Authorization,
                                value = "$BEARER_PREFIX$readToken",
                            )
                        }
                        response.status to response.bodyAsTextSafe()
                    } catch (exception: ResponseException) {
                        exception.response.status to exception.response.bodyAsTextSafe()
                    }
                }
            }
            when {
                status.isSuccess() -> ConnectionCheckOk(message = "TMDB token verified.")
                status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden ->
                    ConnectionCheckFailed(message = "TMDB rejected the token (HTTP ${status.value}).")
                else -> ConnectionCheckFailed(
                    message = "TMDB returned HTTP ${status.value}.",
                    detail = body.takeIf { it.isNotBlank() },
                )
            }
        } catch (_: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            ConnectionCheckFailed(message = "Timed out reaching TMDB after ${timeout.inWholeSeconds}s.")
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            ConnectionCheckFailed(message = "TMDB unreachable: ${exception.redactedMessage()}")
        }

        fun httpClient(
            readToken: String,
            engine: HttpClientEngine = CIO.create(),
        ) = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest {
                url(BASE_URL)
                bearerAuth(readToken)
            }
        }
    }
}

internal const val ANIMATION_GENRE_ID = 16

private const val PARAM_APPEND_TO_RESPONSE = "append_to_response"
private const val PARAM_INCLUDE_IMAGE_LANGUAGE = "include_image_language"
private const val INCLUDE_IMAGE_LANGUAGES = "en,null"
private const val PARAM_PAGE = "page"
private const val PARAM_WITH_GENRES = "with_genres"
private const val PARAM_SORT_BY = "sort_by"
private const val SORT_POPULARITY_DESC = "popularity.desc"

private val MediaType.path: String
    get() = when (this) {
        MediaType.MOVIE -> TMDB_MEDIA_TYPE_MOVIE
        MediaType.SHOW -> TMDB_MEDIA_TYPE_TV
    }

private fun HttpRequestBuilder.discoverParameters(genreIds: List<Int>) {
    parameter(
        key = PARAM_WITH_GENRES,
        value = genreIds.joinToString(separator = ","),
    )
    parameter(
        key = PARAM_SORT_BY,
        value = SORT_POPULARITY_DESC,
    )
}

private fun HttpRequestBuilder.detailExtras() {
    parameter(
        key = PARAM_APPEND_TO_RESPONSE,
        value = DETAIL_EXTRAS,
    )
    // Images come back only in these languages; null is a logo without words in any language.
    parameter(
        key = PARAM_INCLUDE_IMAGE_LANGUAGE,
        value = INCLUDE_IMAGE_LANGUAGES,
    )
}
