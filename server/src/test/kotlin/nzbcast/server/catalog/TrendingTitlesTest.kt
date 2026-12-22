package nzbcast.server.catalog

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import nzbcast.shared.MediaType
import nzbcast.shared.TitleSummary
import nzbcast.shared.TrendingList
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

private const val PAGE_SIZE = 20

class TrendingTitlesTest {
    private val trendingRequests = AtomicInteger()
    private var now = Instant.EPOCH

    /** Each page holds the next 20 ids, and [offers] is a title's JSON of regions, or null for a TMDB error. */
    private fun trending(
        region: String = "US",
        sources: Set<TrendingSource> = TrendingSource.ALL,
        anime: (Int) -> Boolean = { false },
        offers: (Int) -> String?,
    ) = TrendingTitles(
        tmdb = TmdbClient(
            TmdbClient.httpClient(
                readToken = "token",
                engine = MockEngine { request ->
                    val path = request.url.encodedPath
                    val body = if (path.startsWith("/3/trending/")) {
                        trendingRequests.incrementAndGet()
                        page(
                            number = request.url.parameters["page"]!!.toInt(),
                            anime = anime,
                        )
                    } else {
                        offers(path.split("/")[3].toInt())?.let { """{"results":$it}""" }
                    }
                    respond(
                        content = body.orEmpty(),
                        status = if (body == null) HttpStatusCode.InternalServerError else HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                },
            ),
        ),
        region = Region.fromSetting(region),
        sources = sources,
        clock = { now },
    )

    private fun page(
        number: Int,
        anime: (Int) -> Boolean,
    ): String {
        val first = (number - 1) * PAGE_SIZE + 1
        val results = (first until first + PAGE_SIZE).joinToString(",") {
            val language = if (anime(it)) "ja" else "en"
            """{"id":$it,"name":"Sample Show $it","first_air_date":"2021-09-15","poster_path":"/$it.jpg",""" +
                """"original_language":"$language","genre_ids":[16]}"""
        }
        return """{"page":$number,"results":[$results]}"""
    }

    private suspend fun TrendingTitles.ids() = titles(TrendingList.SHOWS).map { it.tmdbId }

    @Test
    fun `titles nobody offers in the region give way to the next trending ones`() = runTest {
        val titles = trending { id ->
            when (id) {
                1 -> "{}"
                2 -> """{"TR":{"flatrate":[{"provider_id":8}]}}"""
                3 -> """{"US":{"link":"https://example.com"}}"""
                else -> """{"US":{"flatrate":[{"provider_id":8}]}}"""
            }
        }

        assertEquals(
            expected = (4..23).toList(),
            actual = titles.ids(),
        )
    }

    @Test
    fun `shows count only on a major service, in the chosen region`() = runTest {
        val offers = listOf(
            """{"GB":{"flatrate":[{"provider_id":8}]}}""",
            """{"GB":{"ads":[{"provider_id":999999},{"provider_id":337}]}}""",
            """{"GB":{"flatrate":[{"provider_id":999999}]}}""",
            """{"GB":{"buy":[{"provider_id":8}]}}""",
            """{"US":{"flatrate":[{"provider_id":8}]}}""",
        )
        val titles = trending(region = "GB") { id -> offers.getOrElse(id - 1) { "{}" } }

        assertEquals(
            expected = listOf(1, 2),
            actual = titles.ids(),
        )
    }

    @Test
    fun `movies also count when any store rents or sells them`() = runTest {
        val offers = listOf(
            """{"US":{"flatrate":[{"provider_id":8}]}}""",
            """{"US":{"rent":[{"provider_id":999999}]}}""",
            """{"US":{"buy":[{"provider_id":999999}]}}""",
            """{"US":{"flatrate":[{"provider_id":999999}]}}""",
        )
        val titles = trending { id -> offers.getOrElse(id - 1) { "{}" } }

        assertEquals(
            expected = listOf(1, 2, 3),
            actual = titles.titles(TrendingList.MOVIES).map { it.tmdbId },
        )
    }

    @Test
    fun `only the chosen sources count`() = runTest {
        val offers = listOf(
            """{"US":{"flatrate":[{"provider_id":8}]}}""",
            """{"US":{"flatrate":[{"provider_id":15}]}}""",
            """{"US":{"rent":[{"provider_id":2}]}}""",
        )
        suspend fun ids(source: TrendingSource) = trending(sources = setOf(source)) { id ->
            offers.getOrElse(id - 1) { "{}" }
        }.titles(TrendingList.MOVIES).map { it.tmdbId }

        assertEquals(listOf(2), ids(TrendingSource.HULU))
        assertEquals(listOf(3), ids(TrendingSource.RENT_OR_BUY))
    }

    @Test
    fun `anime is listed apart from other shows`() = runTest {
        val titles = trending(anime = { it % 10 == 0 }) { """{"US":{"flatrate":[{"provider_id":8}]}}""" }

        assertEquals(
            expected = (1..22).filter { it % 10 != 0 },
            actual = titles.ids(),
        )
        assertEquals(
            expected = (10..200 step 10).toList(),
            actual = titles.titles(TrendingList.ANIME).map { it.tmdbId },
        )
    }

    @Test
    fun `anime counts on its own services, whatever the chosen sources`() = runTest {
        val providers = listOf(283, 1968, 8, 15, 9, 337)
        val titles = trending(
            sources = setOf(TrendingSource.DISNEY_PLUS),
            anime = { true },
        ) { id -> providers.getOrNull(id - 1)?.let { """{"US":{"flatrate":[{"provider_id":$it}]}}""" } ?: "{}" }

        assertEquals(
            expected = listOf(1, 2, 3, 4, 5),
            actual = titles.titles(TrendingList.ANIME).map { it.tmdbId },
        )
        assertEquals(15, trendingRequests.get())
    }

    @Test
    fun `titles take the endpoint's type`() = runTest {
        // Typed endpoints (trending/movie, trending/tv) omit media_type.
        val titles = trending { """{"US":{"flatrate":[{"provider_id":8}]}}""" }

        assertEquals(
            expected = TitleSummary(
                tmdbId = 1,
                type = MediaType.SHOW,
                name = "Sample Show 1",
                year = 2021,
                posterUrl = "https://image.tmdb.org/t/p/w342/1.jpg",
                releaseDate = "2021-09-15",
            ),
            actual = titles.titles(TrendingList.SHOWS).first(),
        )
    }

    @Test
    fun `requests share one load, which lasts an hour`() = runTest {
        val titles = trending { """{"US":{"flatrate":[{"provider_id":8}]}}""" }

        List(3) { async { titles.ids() } }.awaitAll()
        assertEquals(1, trendingRequests.get())

        now += Duration.ofHours(1)
        titles.ids()
        assertEquals(2, trendingRequests.get())
    }

    @Test
    fun `a title TMDB will not answer for stays, and is asked about again`() = runTest {
        var failing = true
        val titles = trending { id ->
            when {
                id != 1 -> """{"US":{"flatrate":[{"provider_id":8}]}}"""
                failing -> null
                else -> "{}"
            }
        }

        assertEquals(1, titles.ids().first())

        failing = false
        assertEquals(2, titles.ids().first())
    }
}
