package nzbcast.server.sources

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nzbcast.api.Outcome
import nzbcast.server.UpstreamService
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.catalog.TmdbDetail
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.SeriesReleaseGroupStore
import nzbcast.server.logs.redactedMessage
import nzbcast.shared.PlayTarget
import nzbcast.shared.Source
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap

private val SEARCH_CACHE_TTL: Duration = Duration.ofMinutes(10)
private const val SEARCH_LOCK_STRIPES = 32

class SourceService(
    private val tmdb: TmdbClient,
    /** Searched together, their results merged; see [mergeResults]. */
    private val indexers: List<NewznabClient>,
    /** The Audio setting; null plays each title in its original language. */
    private val language: Language?,
    private val failedReleases: FailedReleaseStore,
    private val seriesReleaseGroups: SeriesReleaseGroupStore,
    private val maxQuality: MaxQuality = MaxQuality.DEFAULT,
    private val clock: () -> Instant = Instant::now,
) {
    // Filled by each listing, which every play and the source picker start with, so it need not survive a restart.
    private val itemsById = ConcurrentHashMap<String, NewznabItem>()

    // ponytail: never pruned; one entry per title or episode looked at, small for a household.
    private val searchCache = ConcurrentHashMap<PlayTarget, Search>()
    private val searchLocks = List(SEARCH_LOCK_STRIPES) { Mutex() }

    /** An indexer search for a title or episode, with TMDB's code for the language it was made in. */
    private class Search(
        val searchedAt: Instant,
        val items: List<NewznabItem>,
        val originalLanguage: String?,
    )

    suspend fun sources(target: PlayTarget): Outcome<List<Source>> {
        val search = when (val outcome = cachedSearch(target)) {
            is Outcome.Ok -> outcome.value
            is Outcome.Unavailable -> return outcome
        }
        search.items.forEach { itemsById[it.guid] = it }
        val original = search.originalLanguage
        val preferredGroup = (target as? PlayTarget.Episode)?.let { seriesReleaseGroups.groupFor(it.tmdbId) }
        return Outcome.Ok(
            rankSources(
                items = search.items,
                failedIds = failedReleases.all(),
                now = ZonedDateTime.now(),
                language = language ?: Language.entries.firstOrNull { it.code == original },
                // Untagged releases carry the original audio.
                untaggedFits = language == null || language.code == original,
                preferredReleaseGroup = preferredGroup,
                maxQuality = maxQuality,
            ),
        )
    }

    /**
     * Long-running anime is often numbered continuously ("Long Series - 1100", or "S22E1100"), which the indexer's
     * season and episode search misses or finds only a few of. Searches the title and that number, keeping only
     * releases that name it.
     * Specials (season 0) have no absolute number.
     */
    private suspend fun animeByAbsoluteNumber(
        show: TmdbDetail,
        target: PlayTarget.Episode,
        /** The episode's number in the seasons releases use, when TMDB numbers it otherwise. */
        release: Pair<Int, Int>?,
    ): List<NewznabItem> {
        if (!show.isAnime || target.season < 1) return emptyList()
        val absolute = show.absoluteEpisode(
            season = target.season,
            episode = target.episode,
        )
        return fromAll { it.text("${show.name.orEmpty()} $absolute") }
            .filter {
                namesEpisode(
                    title = it.title,
                    showName = show.name.orEmpty(),
                    season = target.season,
                    episode = target.episode,
                    absolute = absolute,
                ) || release != null && namesEpisode(
                    title = it.title,
                    showName = show.name.orEmpty(),
                    season = release.first,
                    episode = release.second,
                    absolute = 0, // the absolute number was matched above, against TMDB's numbering
                )
            }
    }

    /**
     * For anime TMDB keeps in one long season, where [target] falls in the seasons releases use, from the show's
     * episode groups (for example, S01E25 mapping to S02E01). Null for other shows, or when TMDB cannot say.
     */
    private suspend fun animeReleaseNumber(
        show: TmdbDetail,
        target: PlayTarget.Episode,
    ): Pair<Int, Int>? {
        if (!show.isAnime || target.season < 1) return null
        return try {
            val ordering = tmdb.episodeGroups(target.tmdbId).results.releaseOrdering() ?: return null
            tmdb.episodeGroup(ordering.id).releaseNumber(
                season = target.season,
                episode = target.episode,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            println("TMDB episode groups failed for ${show.name}: ${exception.message}")
            null
        }
    }

    /** Populates the search cache for [target] ahead of playback, sharing any in-flight search. */
    suspend fun warm(target: PlayTarget) {
        cachedSearch(target)
    }

    /**
     * The indexer's results for [target], reused for [SEARCH_CACHE_TTL] so pre-warming and retries skip duplicate
     * indexer calls. Ranking is redone each time, as failures and release group preferences change it.
     */
    private suspend fun cachedSearch(target: PlayTarget): Outcome<Search> {
        freshSearch(target)?.let { return Outcome.Ok(it) }
        return withSearchLock(target) {
            freshSearch(target)?.let { return@withSearchLock Outcome.Ok(it) }
            val detail = try {
                when (target) {
                    is PlayTarget.Movie -> tmdb.movie(target.tmdbId)
                    is PlayTarget.Episode -> tmdb.show(target.tmdbId)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                return@withSearchLock unavailable(
                    service = UpstreamService.TMDB,
                    exception = exception,
                )
            }
            val items = try {
                search(
                    target = target,
                    detail = detail,
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                return@withSearchLock unavailable(
                    service = UpstreamService.INDEXER,
                    exception = exception,
                )
            }
            val search = Search(
                searchedAt = clock(),
                items = items,
                originalLanguage = detail.originalLanguage,
            )
            searchCache[target] = search
            Outcome.Ok(search)
        }
    }

    private fun freshSearch(target: PlayTarget): Search? = searchCache[target]
        ?.takeIf { Duration.between(it.searchedAt, clock()) < SEARCH_CACHE_TTL }

    private suspend inline fun <T> withSearchLock(
        target: PlayTarget,
        block: () -> T,
    ): T = searchLocks[(target.hashCode() and Int.MAX_VALUE) % searchLocks.size].withLock { block() }

    private fun unavailable(
        service: String,
        exception: Exception,
    ) = Outcome.Unavailable(
        service = service,
        reason = exception.redactedMessage(),
    )

    /** Releases for [target], whose TMDB [detail] is given; none for a title without an IMDb or TVDB id. */
    private suspend fun search(
        target: PlayTarget,
        detail: TmdbDetail,
    ): List<NewznabItem> = when (target) {
        is PlayTarget.Movie -> {
            val imdbId = detail.externalIds?.imdbId
                ?: return emptyList()
            fromAll { it.movie(imdbId) }
        }
        is PlayTarget.Episode -> {
            val show = detail
            val tvdbId = show.externalIds?.tvdbId
                ?: return emptyList()
            val release = animeReleaseNumber(show, target)
            val numbers = listOf(target.season to target.episode) + listOfNotNull(release)
            val bySeason = numbers.map { [season, episode] ->
                suspend {
                    fromAll {
                        it.episode(
                            tvdbId = tvdbId,
                            season = season,
                            episode = episode,
                        )
                    }
                }
            }
            val byAbsoluteNumber = if (show.isAnime && target.season >= 1) {
                listOf(suspend { animeByAbsoluteNumber(show, target, release) })
            } else {
                emptyList()
            }
            val rounds = (bySeason + byAbsoluteNumber).runTogether()
            rounds.forEach { round -> round.exceptionOrNull()?.let { println("Episode search failed: ${it.message}") } }
            mergeResults(rounds)
        }
    }

    /**
     * TMDB's ISO 639-1 code for the language [target] was made in, such as "ja", from its last search: every play
     * starts with one. Null when it was never searched.
     */
    fun originalLanguage(target: PlayTarget): String? = searchCache[target]?.originalLanguage

    fun item(sourceId: String): NewznabItem? = itemsById[sourceId]

    /** The link carries its own indexer's key, so any client can fetch it. */
    suspend fun nzb(item: NewznabItem): ByteArray = indexers.first().nzb(item.link)

    suspend fun markFailed(sourceId: String) = failedReleases.markFailed(sourceId)

    /** Every release known to be dead. */
    suspend fun failedIds(): Set<String> = failedReleases.all()

    /** [search] run on every indexer at once. One that fails is logged and skipped. */
    private suspend fun fromAll(search: suspend (NewznabClient) -> List<NewznabItem>): List<NewznabItem> {
        val results = indexers
            .map { indexer -> suspend { search(indexer) } }
            .runTogether()
        results.forEachIndexed { index, result ->
            result.exceptionOrNull()?.let { println("Indexer ${index + 1} failed: ${it.message}") }
        }
        return mergeResults(results)
    }
}

/** Runs every search at once, each one's failure kept in its result. */
private suspend fun <T> List<suspend () -> T>.runTogether(): List<Result<T>> = coroutineScope {
    map { search ->
        async {
            try {
                Result.success(search())
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Result.failure(exception)
            }
        }
    }.awaitAll()
}
