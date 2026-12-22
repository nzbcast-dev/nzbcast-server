package nzbcast.server.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nzbcast.shared.MediaType
import nzbcast.shared.TitleSummary
import java.time.Duration
import java.time.Instant

private const val MAX_TITLES = 20

/** TMDB pages of 20 read, at most, to find [MAX_TITLES] in the region. */
private const val MAX_PAGES = 5

private val CACHE_TTL: Duration = Duration.ofHours(1)

/**
 * TMDB's trending titles that one of [sources] offers in [region]. TMDB's own list is worldwide, so it has titles never
 * released in the region. Titles in [hidden], found not to play, are left out too.
 */
class TrendingTitles(
    private val tmdb: TmdbClient,
    private val region: Region,
    private val sources: Set<TrendingSource>,
    private val hidden: suspend (MediaType) -> Set<Int> = { emptySet() },
    private val clock: () -> Instant = Instant::now,
) {
    private val providerIds = sources.flatMap { it.providerIds }.toSet()
    private val salesCount = TrendingSource.RENT_OR_BUY in sources
    private val lists = MediaType.entries.associateWith { CachedList() }

    /** The titles offered in the region from the first [pagesRead] pages, in trending order. */
    private class CachedList {
        val lock = Mutex()
        val offered = mutableListOf<TitleSummary>()
        val seen = mutableSetOf<Int>()
        var pagesRead = 0
        var freshUntil: Instant = Instant.MIN

        fun reset() {
            offered.clear()
            seen.clear()
            pagesRead = 0
        }
    }

    /** Null [watchable] when TMDB would not say. */
    private class Checked(
        val title: TitleSummary,
        val watchable: Boolean?,
    )

    suspend fun titles(type: MediaType): List<TitleSummary> {
        val hiddenIds = hidden(type)
        return load(
            type = type,
            hiddenIds = hiddenIds,
        ).filter { it.tmdbId !in hiddenIds }.take(MAX_TITLES)
    }

    /** The titles [titles] lists or would list if they played: hidden ones have to be tested again to return. */
    suspend fun candidates(type: MediaType): List<TitleSummary> {
        val shown = titles(type).map { it.tmdbId }.toSet()
        val offered = load(
            type = type,
            hiddenIds = hidden(type),
        )
        return offered.take(offered.indexOfLast { it.tmdbId in shown } + 1)
    }

    /** Reads pages until [MAX_TITLES] offered titles are not in [hiddenIds], keeping what was read for [CACHE_TTL]. */
    private suspend fun load(
        type: MediaType,
        hiddenIds: Set<Int>,
    ): List<TitleSummary> {
        val list = lists.getValue(type)

        // Held while loading, so requests that arrive together share one load.
        return list.lock.withLock {
            if (clock() >= list.freshUntil) {
                list.reset()
                list.freshUntil = clock() + CACHE_TTL
            }

            try {
                while (list.pagesRead < MAX_PAGES && list.offered.count { it.tmdbId !in hiddenIds } < MAX_TITLES) {
                    list.readPage(type)
                }
            } catch (exception: Exception) {
                list.freshUntil = Instant.MIN
                throw exception
            }

            list.offered.toList()
        }
    }

    private suspend fun CachedList.readPage(type: MediaType) {
        // A title can move to the next page between requests.
        val titles = tmdb.trending(
            type = type,
            page = pagesRead + 1,
        ).toSummaries(endpointType = type).filter { seen.add(it.tmdbId) }

        val checked = check(titles)
        offered += checked.filter { it.watchable != false }.map { it.title }
        pagesRead++

        // A list with a title TMDB would not answer for is not kept, so the next request asks again.
        if (checked.any { it.watchable == null }) freshUntil = Instant.MIN
    }

    private suspend fun check(titles: List<TitleSummary>): List<Checked> = coroutineScope {
        titles.map { title ->
            async {
                Checked(
                    title = title,
                    watchable = isWatchable(title),
                )
            }
        }.awaitAll()
    }

    private suspend fun isWatchable(title: TitleSummary): Boolean? = try {
        val providers = tmdb.watchProviders(
            type = title.type,
            id = title.tmdbId,
        )
        val offers = providers.results[region.code]
        when {
            offers == null -> false
            offers.streamingIds.any { it in providerIds } -> true
            else -> salesCount && title.type == MediaType.MOVIE && offers.forSale
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        println("TMDB watch providers failed for ${title.name}: ${exception.message}")
        null
    }
}
