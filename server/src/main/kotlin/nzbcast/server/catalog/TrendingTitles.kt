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
 * released in the region.
 */
class TrendingTitles(
    private val tmdb: TmdbClient,
    private val region: Region,
    private val sources: Set<TrendingSource>,
    private val clock: () -> Instant = Instant::now,
) {
    private val providerIds = sources.flatMap { it.providerIds }.toSet()
    private val salesCount = TrendingSource.RENT_OR_BUY in sources
    private val lists = MediaType.entries.associateWith { CachedList() }

    private class CachedList {
        val lock = Mutex()
        var titles: List<TitleSummary> = emptyList()
        var freshUntil: Instant = Instant.MIN
    }

    /** Null [watchable] when TMDB would not say. */
    private class Checked(
        val title: TitleSummary,
        val watchable: Boolean?,
    )

    suspend fun titles(type: MediaType): List<TitleSummary> {
        val cached = lists.getValue(type)

        // Held while loading, so requests that arrive together share one load.
        return cached.lock.withLock {
            if (clock() < cached.freshUntil) return@withLock cached.titles

            val checked = load(type)
            val titles = checked.map { it.title }

            // A list with a title TMDB would not answer for is not kept, so the next request asks again.
            if (checked.none { it.watchable == null }) {
                cached.titles = titles
                cached.freshUntil = clock() + CACHE_TTL
            }
            titles
        }
    }

    private suspend fun load(type: MediaType): List<Checked> {
        val seen = mutableSetOf<Int>()
        val kept = mutableListOf<Checked>()

        for (page in 1..MAX_PAGES) {
            // A title can move to the next page between requests.
            val titles = tmdb.trending(
                type = type,
                page = page,
            ).toSummaries(endpointType = type).filter { seen.add(it.tmdbId) }

            kept += check(titles).filter { it.watchable != false }
            if (kept.size >= MAX_TITLES) break
        }

        return kept.take(MAX_TITLES)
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
