package nzbcast.server.catalog

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import nzbcast.api.Outcome
import nzbcast.shared.AnimeFilter
import nzbcast.shared.Genre
import nzbcast.shared.MediaType
import nzbcast.shared.TitleDetail
import nzbcast.shared.TitleList
import nzbcast.shared.TrendingList
import nzbcast.server.library.LibraryDatabase
import nzbcast.server.library.MyListStore
import nzbcast.server.library.UnavailableStore
import nzbcast.server.library.ProgressStore
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CatalogServiceTest {
    private fun service(
        status: HttpStatusCode = HttpStatusCode.OK,
        body: String,
    ): CatalogService {
        val database = LibraryDatabase.open(createTempDirectory().resolve("library.db"))
        return CatalogService(
            omdb = null,
            progress = ProgressStore(database),
            myList = MyListStore(database),
            unavailable = UnavailableStore(database),
            tmdb = TmdbClient(
                TmdbClient.httpClient(
                    readToken = "token",
                    engine = MockEngine {
                        respond(
                            content = body,
                            status = status,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                ),
            ),
        )
    }

    @Test
    fun `search keeps movies and shows and drops people`() = runTest {
        val body = """
            {"page":1,"results":[
              {"id":1,"media_type":"movie","title":"Sample Movie"},
              {"id":2,"media_type":"tv","name":"Sample Show"},
              {"id":3,"media_type":"person","name":"Someone"}
            ]}
        """.trimIndent()

        val titles = assertIs<Outcome.Ok<TitleList>>(service(body = body).search("x")).value.titles

        assertEquals(
            expected = listOf(MediaType.MOVIE, MediaType.SHOW),
            actual = titles.map { it.type },
        )
    }

    @Test
    fun `search keeps titles in every genre asked for`() = runTest {
        val body = """
            {"page":1,"results":[
              {"id":1,"media_type":"movie","title":"Sample Movie","genre_ids":[16,35]},
              {"id":2,"media_type":"tv","name":"Sample Show","genre_ids":[16]},
              {"id":3,"media_type":"tv","name":"Other Show"}
            ]}
        """.trimIndent()

        val outcome = service(body = body).search(
            query = "x",
            genreIds = listOf(16, 35),
        )

        assertEquals(
            expected = listOf(1),
            actual = assertIs<Outcome.Ok<TitleList>>(outcome).value.titles.map { it.tmdbId },
        )
    }

    @Test
    fun `byGenres leaves anime out only when asked to`() = runTest {
        val body = """
            {"page":1,"results":[
              {"id":1,"name":"Sample Show","original_language":"en","genre_ids":[16]},
              {"id":2,"name":"Sample Anime","original_language":"ja","genre_ids":[16]}
            ]}
        """.trimIndent()
        val catalog = service(body = body)

        val all = catalog.byGenres(
            type = MediaType.SHOW,
            genreIds = listOf(16),
        )
        val withoutAnime = catalog.byGenres(
            type = MediaType.SHOW,
            genreIds = listOf(16),
            anime = AnimeFilter.EXCLUDED,
        )

        assertEquals(
            expected = listOf(1, 2),
            actual = assertIs<Outcome.Ok<TitleList>>(all).value.titles.map { it.tmdbId },
        )
        assertEquals(
            expected = listOf(1),
            actual = assertIs<Outcome.Ok<TitleList>>(withoutAnime).value.titles.map { it.tmdbId },
        )
    }

    @Test
    fun `a title has its US age rating, studio, latest episode and length`() = runTest {
        val movie = service(
            body = """
                {"id":1,"title":"Sample Movie","runtime":90,"production_companies":[{"name":"Sample Pictures"}],
                 "release_dates":{"results":[
                   {"iso_3166_1":"GB","release_dates":[{"certification":"15"}]},
                   {"iso_3166_1":"US","release_dates":[{"certification":""},{"certification":"R"}]}
                 ]}}
            """.trimIndent(),
        ).detail(
            type = MediaType.MOVIE,
            tmdbId = 1,
        )
        val show = service(
            body = """
                {"id":2,"name":"Sample Show","networks":[{"name":"Sample Network"}],
                 "production_companies":[{"name":"Sample Pictures"}],
                 "last_episode_to_air":{"season_number":1,"episode_number":2,"air_date":"2024-05-06","runtime":45},
                 "content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-14"}]}}
            """.trimIndent(),
        ).detail(
            type = MediaType.SHOW,
            tmdbId = 2,
        )

        val movieDetail = assertIs<Outcome.Ok<TitleDetail>>(movie).value
        assertEquals("R", movieDetail.officialRating)
        assertEquals("Sample Pictures", movieDetail.studio)

        val showDetail = assertIs<Outcome.Ok<TitleDetail>>(show).value
        assertEquals("TV-14", showDetail.officialRating)
        assertEquals("Sample Network", showDetail.studio)
        assertEquals("2024-05-06", showDetail.latestEpisodeDate)
        assertEquals(45, showDetail.runtimeMinutes)
    }

    @Test
    fun `upstream error becomes unavailable`() = runTest {
        val outcome = service(
            status = HttpStatusCode.Unauthorized,
            body = """{"status_message":"Invalid API key"}""",
        ).trending(TrendingList.SHOWS)

        assertIs<Outcome.Unavailable>(outcome)
    }

    @Test
    fun `OMDb ratings parse Rotten Tomatoes and ignore unrated`() {
        val response = OmdbResponse(
            ratings = listOf(
                OmdbRating(source = "Internet Movie Database", value = "8.0/10"),
                OmdbRating(source = "Rotten Tomatoes", value = "93%"),
            ),
            imdbRating = "N/A",
        )

        assertEquals(
            expected = nzbcast.shared.Ratings(
                rottenTomatoesPercent = 93,
                imdbRating = null,
            ),
            actual = response.toRatings(),
        )
    }

    @Test
    fun `genres caches movie and TV genre lists and deduplicates combined list`() = runTest {
        var requests = 0
        val database = LibraryDatabase.open(createTempDirectory().resolve("library.db"))
        val catalog = CatalogService(
            omdb = null,
            progress = ProgressStore(database),
            myList = MyListStore(database),
            unavailable = UnavailableStore(database),
            tmdb = TmdbClient(
                TmdbClient.httpClient(
                    readToken = "token",
                    engine = MockEngine { request ->
                        requests++
                        val movieGenres =
                            """{"genres":[{"id":28,"name":"Action"},{"id":16,"name":"Animation"}]}"""
                        val tvGenres =
                            """{"genres":[{"id":16,"name":"Animation"},{"id":10765,"name":"Sci-Fi & Fantasy"}]}"""
                        val body = when (request.url.encodedPath) {
                            "/3/genre/movie/list" -> movieGenres
                            "/3/genre/tv/list" -> tvGenres
                            else -> """{"genres":[]}"""
                        }
                        respond(
                            content = body,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                ),
            ),
        )

        val combined = assertIs<Outcome.Ok<List<Genre>>>(catalog.genres()).value
        assertEquals(
            expected = listOf(
                Genre(id = 28, name = "Action"),
                Genre(id = 16, name = "Animation"),
                Genre(id = 10765, name = "Sci-Fi & Fantasy"),
            ),
            actual = combined,
        )
        assertEquals(2, requests)

        // Second call uses the cache without hitting TMDB again.
        assertEquals(
            expected = listOf(Genre(id = 28, name = "Action"), Genre(id = 16, name = "Animation")),
            actual = assertIs<Outcome.Ok<List<Genre>>>(catalog.genres(MediaType.MOVIE)).value,
        )
        assertEquals(2, requests)
    }

    @Test
    fun `byGenres calls TMDB discover with comma-separated genre ids`() = runTest {
        var requestedPath = ""
        var withGenres = ""
        val database = LibraryDatabase.open(createTempDirectory().resolve("library.db"))
        val catalog = CatalogService(
            omdb = null,
            progress = ProgressStore(database),
            myList = MyListStore(database),
            unavailable = UnavailableStore(database),
            tmdb = TmdbClient(
                TmdbClient.httpClient(
                    readToken = "token",
                    engine = MockEngine { request ->
                        requestedPath = request.url.encodedPath
                        withGenres = request.url.parameters["with_genres"].orEmpty()
                        val results =
                            """{"page":1,"results":[{"id":5,"title":"Example Film","release_date":"2020-06-25"}]}"""
                        respond(
                            content = results,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                ),
            ),
        )

        val found = assertIs<Outcome.Ok<TitleList>>(
            catalog.byGenres(
                type = MediaType.MOVIE,
                genreIds = listOf(28, 878),
            ),
        ).value.titles

        assertEquals("/3/discover/movie", requestedPath)
        assertEquals("28,878", withGenres)
        assertEquals(listOf("Example Film"), found.map { it.name })
        assertEquals(listOf<String?>("2020-06-25"), found.map { it.releaseDate })
    }
}
