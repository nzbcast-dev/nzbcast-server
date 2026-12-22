package nzbcast.server.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nzbcast.shared.MediaType
import nzbcast.shared.TitleSummary
import nzbcast.shared.TrendingList
import java.time.Duration
import java.time.Instant

private const val MAX_TITLES = 20

/** TMDB pages of 20 read, at most, to find [MAX_TITLES] in the region. Few trending shows are anime. */
private val TrendingList.maxPages: Int
    get() = when (this) {
        TrendingList.MOVIES,
        TrendingList.SHOWS -> 5
        TrendingList.ANIME -> 15
    }

/** Crunchyroll, on its own and as an Amazon channel. */
private val CRUNCHYROLL_PROVIDER_IDS = setOf(283, 1968)

/** The services whose anime is listed, whatever the settings say: Crunchyroll, Netflix, Hulu and Prime Video. */
private val ANIME_PROVIDER_IDS = CRUNCHYROLL_PROVIDER_IDS +
    TrendingSource.NETFLIX.providerIds +
    TrendingSource.HULU.providerIds +
    TrendingSource.PRIME_VIDEO.providerIds

private val CACHE_TTL: Duration = Duration.ofHours(1)

/**
 * TMDB's trending titles that one of [sources] offers in [region]; for anime, one of its own services. TMDB's own list
 * is worldwide, so it has titles never released in the region. Titles in [hidden], found not to play, are left out too.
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
    private val lists = TrendingList.entries.associateWith { CachedList() }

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

    suspend fun titles(list: TrendingList): List<TitleSummary> {
        val hiddenIds = hidden(list.type)
        return load(
            list = list,
            hiddenIds = hiddenIds,
        ).filter { it.tmdbId !in hiddenIds }.take(MAX_TITLES)
    }

    /** The titles [titles] lists or would list if they played: hidden ones have to be tested again to return. */
    suspend fun candidates(list: TrendingList): List<TitleSummary> {
        val shown = titles(list).map { it.tmdbId }.toSet()
        val offered = load(
            list = list,
            hiddenIds = hidden(list.type),
        )
        return offered.take(offered.indexOfLast { it.tmdbId in shown } + 1)
    }

    /** Reads pages until [MAX_TITLES] offered titles are not in [hiddenIds], keeping what was read for [CACHE_TTL]. */
    private suspend fun load(
        list: TrendingList,
        hiddenIds: Set<Int>,
    ): List<TitleSummary> {
        val cached = lists.getValue(list)

        // Held while loading, so requests that arrive together share one load.
        return cached.lock.withLock {
            if (clock() >= cached.freshUntil) {
                cached.reset()
                cached.freshUntil = clock() + CACHE_TTL
            }

            try {
                while (
                    cached.pagesRead < list.maxPages &&
                    cached.offered.count { it.tmdbId !in hiddenIds } < MAX_TITLES
                ) {
                    cached.readPage(list)
                }
            } catch (exception: Exception) {
                cached.freshUntil = Instant.MIN
                throw exception
            }

            cached.offered.toList()
        }
    }

    private suspend fun CachedList.readPage(list: TrendingList) {
        val page = tmdb.trending(
            type = list.type,
            page = pagesRead + 1,
        )
        // A title can move to the next page between requests.
        val titles = page.copy(results = page.results.filter { it.belongsIn(list) })
            .toSummaries(endpointType = list.type)
            .filter { seen.add(it.tmdbId) }

        val checked = check(
            list = list,
            titles = titles,
        )
        offered += checked.filter { it.watchable != false }.map { it.title }
        pagesRead++

        // A list with a title TMDB would not answer for is not kept, so the next request asks again.
        if (checked.any { it.watchable == null }) freshUntil = Instant.MIN
    }

    private fun TmdbResult.belongsIn(list: TrendingList): Boolean = when (list) {
        TrendingList.MOVIES -> true
        TrendingList.SHOWS -> !isAnime
        TrendingList.ANIME -> isAnime
    }

    private suspend fun check(
        list: TrendingList,
        titles: List<TitleSummary>,
    ): List<Checked> = coroutineScope {
        titles.map { title ->
            async {
                Checked(
                    title = title,
                    watchable = isWatchable(
                        list = list,
                        title = title,
                    ),
                )
            }
        }.awaitAll()
    }

    private suspend fun isWatchable(
        list: TrendingList,
        title: TitleSummary,
    ): Boolean? = try {
        val providers = tmdb.watchProviders(
            type = title.type,
            id = title.tmdbId,
        )
        val offers = providers.results[region.code]
        val wantedIds = if (list == TrendingList.ANIME) ANIME_PROVIDER_IDS else providerIds
        when {
            offers == null -> false
            offers.streamingIds.any { it in wantedIds } -> true
            else -> salesCount && list == TrendingList.MOVIES && offers.forSale
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        println("TMDB watch providers failed for ${title.name}: ${exception.message}")
        null
    }
}
