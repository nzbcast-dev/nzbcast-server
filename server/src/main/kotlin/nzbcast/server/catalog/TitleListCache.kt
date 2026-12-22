package nzbcast.server.catalog

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nzbcast.api.DEFAULT_TITLE_COUNT
import nzbcast.shared.TitleList
import nzbcast.shared.TitleSummary
import java.time.Duration
import java.time.Instant

/** TMDB answers for no page past this one. */
internal const val TMDB_MAX_PAGES = 500

private const val MAX_LISTS = 100
private const val MAX_PARALLEL_PAGES = 10
private val LIST_TTL: Duration = Duration.ofHours(1)

/**
 * TMDB lists read page by page, only as far as asked for, and kept for [LIST_TTL], so a client that scrolls sees one
 * list that does not shift under it.
 */
internal class TitleListCache(private val clock: () -> Instant = Instant::now) {
    private class ReadList(val freshUntil: Instant) {
        val lock = Mutex()
        val titles = LinkedHashMap<Any, TitleSummary>()
        var pagesRead = 0
        var lastPage = 1
        var totalResults = 0
    }

    /** The most recently used lists, by what was asked for. */
    private val lists = object : LinkedHashMap<Any, ReadList>(MAX_LISTS, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Any, ReadList>): Boolean = size > MAX_LISTS
    }

    /**
     * At least the first [count] titles of the list [key] names, or all it has within [maxPages]. [readPage] gets one
     * page, numbered from 1, and [titlesOf] the titles wanted from it.
     */
    suspend fun load(
        key: Any,
        count: Int,
        maxPages: Int = TMDB_MAX_PAGES,
        readPage: suspend (Int) -> TmdbPage,
        titlesOf: (TmdbPage) -> List<TitleSummary>,
    ): TitleList {
        val list = listFor(key)

        // Held while loading, so requests that arrive together share one load.
        return list.lock.withLock {
            while (list.titles.size < count && list.pagesRead < list.lastPage) {
                val missingPages = (count - list.titles.size + DEFAULT_TITLE_COUNT - 1) / DEFAULT_TITLE_COUNT
                val until = minOf(list.pagesRead + minOf(missingPages, MAX_PARALLEL_PAGES), list.lastPage)
                val pages = coroutineScope {
                    (list.pagesRead + 1..until).map { async { readPage(it) } }.awaitAll()
                }

                // A title can move to the next page between requests.
                for (title in pages.flatMap(titlesOf)) list.titles.putIfAbsent(title.type to title.tmdbId, title)
                list.pagesRead = until
                list.lastPage = minOf(pages.last().totalPages, maxPages)
                list.totalResults = pages.last().totalResults
            }

            val titles = list.titles.values.toList()
            TitleList(
                titles = titles,
                total = if (list.pagesRead >= list.lastPage) {
                    titles.size
                } else {
                    list.totalResults.coerceIn(titles.size + 1, maxPages * DEFAULT_TITLE_COUNT)
                },
            )
        }
    }

    private fun listFor(key: Any): ReadList = synchronized(lists) {
        lists[key]?.takeIf { clock() < it.freshUntil }
            ?: ReadList(freshUntil = clock() + LIST_TTL).also { lists[key] = it }
    }
}
