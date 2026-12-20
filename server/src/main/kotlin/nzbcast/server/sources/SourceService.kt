package nzbcast.server.sources

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nzbcast.api.Outcome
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
     * Long-running anime is released by absolute number ("One Piece - 1100", or "S22E1100"), which the indexer's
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
     * episode groups (Tokyo Revengers' S01E25 is S02E01). Null for other shows, or when TMDB cannot say.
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
     * The indexer's results for [target], reused for [SEARCH_CACHE_TTL]: the TV searches ahead when a title or
     * episode gets focus, so pressing Play skips the indexer. Ranking is redone each time, as failures change it.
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
                    service = "TMDB",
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
                    service = "Indexer",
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
            val byAbsoluteNumber = suspend { animeByAbsoluteNumber(show, target, release) }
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

/**
 * Every answering indexer's results, the first indexer's first. A release several indexers list is kept once, from
 * the first that lists it. Throws the first indexer's failure only when none answered.
 */
internal fun mergeResults(perIndexer: List<Result<List<NewznabItem>>>): List<NewznabItem> {
    if (perIndexer.isNotEmpty() && perIndexer.all { it.isFailure }) perIndexer.first().getOrThrow()
    // ponytail: duplicates go by title, so a live repost named like a dead post is dropped; compare NZB contents
    // if that turns out to matter.
    return perIndexer
        .flatMap { it.getOrDefault(emptyList()) }
        .distinctBy { it.title.lowercase() }
}

private val RESOLUTION = Regex("""(?i)\b(2160|1080|720|576|480)[pi]\b""")

// Whole-disc releases are folders of VOB or BDMV files, and box sets hold several films; neither is one video.
private val NOT_ONE_VIDEO =
    Regex("""(?i)\b(DVD[59R]?|ISO|BDMV|COMPLETE[. ]BLU-?RAY|BD(25|50|66)|BoxSet|Box[. ]Set|Trilogy|Collection)\b""")

// A box set's years, "1999-2003", which come where one film's year would.
private val YEAR_RANGE = Regex("""\b(19|20)\d{2}-(19|20)\d{2}\b""")

// Subtitle languages, which say nothing of the audio: "[ENG][POR-BR][SPA]", "Eng Sub", "English-Subs".
private val SUBTITLE_LANGUAGES = Regex("""(?i)(\[[a-z]{2,3}(-[a-z]{2})?]){2,}|\b[a-z]+[ ._-]?subs?\b""")

// Where a release name's tags start: after its year or its season and episode.
private val TITLE_END = Regex("""(?i)\b((19|20)\d{2}|S\d{1,2}(E\d{1,4})?)\b""")

// Foreign audio in no listed language, or foreign subtitles burned in. Release names often carry a translated title
// too, which no list catches.
private val UNLISTED_FOREIGN = Regex("""(?i)\b(NORDiC|VOSTFR|SUBFRENCH)\b""")

// Several audio tracks, English usually among them; mpv's alang picks it, but the default track may be another.
private val MULTI_LANGUAGE = Regex("""(?i)\b(MULTi|DUAL)\b""")

/**
 * The part of a release name where tags go, after the title, so a title's own words are not read as tags: The Italian
 * Job is not Italian. A name with no year or season, as fansubs are, is all tags. Subtitle languages are left out.
 */
internal fun releaseTags(title: String): String {
    val tags = TITLE_END.find(title)
        ?.let { title.substring(it.range.last + 1) }
        ?: title
    return tags.replace(SUBTITLE_LANGUAGES, " ")
}

/**
 * Drops releases dubbed into a language other than [language] (null: one release names never mark, so any dub) and
 * orders the rest best first: not previously failed, matching [preferredReleaseGroup] when set, in [language] only,
 * untagged too when [untaggedFits], then multi-language, then other untagged; resolution by [maxQuality]; then newest,
 * since older posts are likelier to have lost articles to takedowns.
 */
internal fun rankSources(
    items: List<NewznabItem>,
    failedIds: Set<String>,
    now: ZonedDateTime,
    language: Language?,
    untaggedFits: Boolean,
    preferredReleaseGroup: String? = null,
    maxQuality: MaxQuality = MaxQuality.DEFAULT,
): List<Source> {
    val preferred = preferredReleaseGroup?.trim()?.lowercase()?.ifEmpty { null }
    return items
        .filterNot { NOT_ONE_VIDEO.containsMatchIn(releaseTags(it.title)) || YEAR_RANGE.containsMatchIn(it.title) }
        .filterNot {
            isDubbed(
                tags = releaseTags(it.title),
                language = language,
            )
        }
        .distinctBy { it.guid }
        .map { item ->
            Source(
                id = item.guid,
                releaseName = item.title,
                sizeBytes = item.sizeBytes,
                ageDays = item.published?.let { Duration.between(it, now).toDays().toInt() },
                resolution = RESOLUTION.find(item.title)?.groupValues?.get(1)?.toInt(),
                previouslyFailed = item.guid in failedIds,
            )
        }
        .sortedWith(
            compareBy<Source> { it.previouslyFailed }
                .thenBy { preferred != null && parseReleaseGroup(it.releaseName) != preferred }
                .thenBy {
                    languageRank(
                        tags = releaseTags(it.releaseName),
                        language = language,
                        untaggedFits = untaggedFits,
                    )
                }
                .thenBy { maxQuality.rank(it.resolution) }
                .thenBy { it.ageDays ?: Int.MAX_VALUE },
        )
}

/** Whether a release's [tags] (see [releaseTags]) name only languages other than [language]. */
private fun isDubbed(
    tags: String,
    language: Language?,
): Boolean {
    val foreign = UNLISTED_FOREIGN.containsMatchIn(tags) ||
        Language.entries.any { it != language && it.releaseTag.containsMatchIn(tags) }

    return foreign && language?.releaseTag?.containsMatchIn(tags) != true && !MULTI_LANGUAGE.containsMatchIn(tags)
}

/** 0 for a release in [language] only (or untagged, when [untaggedFits]), 1 for multi-language, 2 for untagged. */
private fun languageRank(
    tags: String,
    language: Language?,
    untaggedFits: Boolean,
) = when {
    MULTI_LANGUAGE.containsMatchIn(tags) -> 1
    language?.releaseTag?.containsMatchIn(tags) == true -> 0
    untaggedFits -> 0
    else -> 2
}
