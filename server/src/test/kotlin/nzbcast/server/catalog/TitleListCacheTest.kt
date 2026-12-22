package nzbcast.server.catalog

import kotlinx.coroutines.test.runTest
import nzbcast.shared.MediaType
import nzbcast.shared.TitleList
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

class TitleListCacheTest {
    private var now = Instant.EPOCH
    private val cache = TitleListCache { now }
    private val pagesRead = CopyOnWriteArrayList<Int>()

    /** A list of 50 titles on three pages, where the second page repeats the last title of the first. */
    private suspend fun load(
        count: Int,
        maxPages: Int = TMDB_MAX_PAGES,
        wanted: (Int) -> Boolean = { true },
    ): TitleList = cache.load(
        key = "list",
        count = count,
        maxPages = maxPages,
        readPage = { page ->
            pagesRead += page
            val ids = ((page - 1) * 20 + 1..minOf(page * 20, 50)) + listOfNotNull(20.takeIf { page == 2 })
            TmdbPage(
                results = ids.map {
                    TmdbResult(
                        id = it,
                        name = "Title $it",
                    )
                },
                totalPages = 3,
                totalResults = 50,
            )
        },
        titlesOf = { page ->
            page.copy(results = page.results.filter { wanted(it.id) }).toSummaries(endpointType = MediaType.SHOW)
        },
    )

    @Test
    fun `pages are read once, as far as asked for, without repeats`() = runTest {
        val first = load(count = 10)
        assertEquals((1..20).toList(), first.titles.map { it.tmdbId })
        assertEquals(50, first.total)
        assertEquals(listOf(1), pagesRead)

        val all = load(count = 100)
        assertEquals((1..50).toList(), all.titles.map { it.tmdbId })
        assertEquals(50, all.total)
        assertEquals(listOf(1, 2, 3), pagesRead.sorted())
    }

    @Test
    fun `the total is exact once every page is read, though titles were left out`() = runTest {
        val some = load(
            count = 5,
            wanted = { it % 2 == 0 },
        )
        assertEquals(50, some.total)

        val all = load(
            count = 100,
            wanted = { it % 2 == 0 },
        )
        assertEquals(25, all.titles.size)
        assertEquals(25, all.total)
    }

    @Test
    fun `reading stops at the last page allowed`() = runTest {
        val list = load(
            count = 100,
            maxPages = 2,
        )

        assertEquals(40, list.titles.size)
        assertEquals(40, list.total)
    }

    @Test
    fun `a list is read again after an hour`() = runTest {
        load(count = 1)
        now += Duration.ofHours(1)
        load(count = 1)

        assertEquals(listOf(1, 1), pagesRead)
    }
}
