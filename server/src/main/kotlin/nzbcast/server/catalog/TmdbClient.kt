package nzbcast.server.catalog

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.io.Closeable

/** Fetched with a title's detail in the same call: the IMDb id for ratings, and titles for "More like this". */
private const val DETAIL_EXTRAS = "external_ids,recommendations,images"

class TmdbClient(private val http: HttpClient) : Closeable {
    suspend fun trendingMovies(): TmdbPage = http.get("trending/movie/week").body()

    suspend fun trendingShows(): TmdbPage = http.get("trending/tv/week").body()


    suspend fun search(query: String): TmdbPage = http.get("search/multi") { parameter("query", query) }.body()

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
        fun httpClient(
            readToken: String,
            engine: HttpClientEngine = CIO.create(),
        ) = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest {
                url("https://api.themoviedb.org/3/")
                bearerAuth(readToken)
            }
        }
    }
}

internal const val ANIMATION_GENRE_ID = 16

private fun HttpRequestBuilder.detailExtras() {
    parameter("append_to_response", DETAIL_EXTRAS)
    // Images come back only in these languages; null is a logo without words in any language.
    parameter("include_image_language", "en,null")
}
