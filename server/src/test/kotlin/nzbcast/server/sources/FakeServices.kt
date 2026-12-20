package nzbcast.server.sources

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.LibraryDatabase
import nzbcast.server.library.SeriesReleaseGroupStore
import org.jetbrains.exposed.v1.jdbc.Database
import kotlin.io.path.createTempDirectory

/** A fresh library in a temporary folder. */
fun testDatabase(): Database = LibraryDatabase.open(createTempDirectory().resolve("library.db"))

/** An engine that answers each request with [answer]'s text for its URL, or a server error when that is null. */
fun fakeEngine(answer: (Url) -> String?) = MockEngine { request ->
    val body = answer(request.url)
    respond(
        content = body.orEmpty(),
        status = if (body == null) HttpStatusCode.InternalServerError else HttpStatusCode.OK,
        headers = headersOf(HttpHeaders.ContentType, "application/json"),
    )
}

/**
 * A [SourceService] over one indexer at https://indexer/api and TMDB, both answered by [answer]. TMDB paths start
 * with /3/, the indexer's with /api.
 */
fun fakeSourceService(
    language: Language? = null,
    indexerApiKey: String = "key",
    failedReleases: FailedReleaseStore = FailedReleaseStore(testDatabase()),
    seriesReleaseGroups: SeriesReleaseGroupStore = SeriesReleaseGroupStore(testDatabase()),
    maxQuality: MaxQuality = MaxQuality.DEFAULT,
    answer: (Url) -> String?,
) = SourceService(
    tmdb = TmdbClient(
        TmdbClient.httpClient(
            readToken = "token",
            engine = fakeEngine(answer),
        ),
    ),
    indexers = listOf(
        NewznabClient(
            http = HttpClient(fakeEngine(answer)) { expectSuccess = true },
            baseUrl = "https://indexer/api",
            apiKey = indexerApiKey,
        ),
    ),
    language = language,
    failedReleases = failedReleases,
    seriesReleaseGroups = seriesReleaseGroups,
    maxQuality = maxQuality,
)

/** An indexer's search answer listing releases named [titles], each with its title as guid. */
fun newznabResults(vararg titles: String): String = titles.joinToString(
    prefix = "<rss><channel>",
    separator = "",
    postfix = "</channel></rss>",
) { title ->
    "<item><title>$title</title><guid>$title</guid><link>https://indexer/get/$title</link></item>"
}
