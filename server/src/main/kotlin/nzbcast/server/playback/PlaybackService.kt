package nzbcast.server.playback

import nzbcast.api.ProbedMedia
import nzbcast.api.TrackChoice
import nzbcast.shared.PlayTarget
import nzbcast.server.sources.LanguagePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import nzbcast.api.Outcome
import nzbcast.server.sources.SourceService
import io.github.carterhudson.usenet.DeadReason
import io.github.carterhudson.usenet.Nzb
import io.github.carterhudson.usenet.OpenResult
import io.github.carterhudson.usenet.UsenetClient
import io.github.carterhudson.usenet.UsenetFile
import io.github.carterhudson.usenet.ktor.StreamRegistry
import nzbcast.shared.PlayRequest
import nzbcast.server.UpstreamService
import nzbcast.server.library.UnavailableStore
import nzbcast.server.logs.redactedMessage
import nzbcast.shared.PlayFailure
import nzbcast.shared.PlayResult
import nzbcast.shared.Source
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val MAX_ATTEMPTS = 20

/** Releases [PlaybackService.check] opens at most: each one fetched can count against an indexer's daily limit. */
private const val MAX_CHECK_ATTEMPTS = 3

private val CHECK_ATTEMPT_TIMEOUT = 1.minutes

/** The service an attempt names when the release itself will never play, as opposed to a service being down. */
private const val DEAD_RELEASE = "Release"

/** Releases tried at once; the first that is ready plays and the others are cancelled. */
private const val PARALLEL_ATTEMPTS = 3

/** Dead releases usually fail in seconds, so keep trying until this much time has gone, not a fixed few. */
private val SEARCH_BUDGET = 3.minutes

/** When a lower-ranked release is ready first, how long a better one still starting may take to catch up. */
private val BETTER_RELEASE_GRACE = 10.seconds

class PlaybackService(
    private val sources: SourceService,
    private val languages: LanguagePreferences,
    private val usenet: UsenetClient,
    private val streams: StreamRegistry,
    private val streamBaseUrl: String,
    /** The provider and its block accounts: a release is dead only when every one of them lacks an article. */
    private val usenetServers: Int,
    private val unavailable: UnavailableStore,
) {
    /**
     * Tries the chosen source, or the ranked list from the top, until one yields a playable file.
     * Dead releases fail fast (missing articles), are remembered, and the next one is tried, until
     * [SEARCH_BUDGET] runs out or [MAX_ATTEMPTS] releases have failed.
     */
    suspend fun play(request: PlayRequest): PlayResult {
        request.failedSourceId?.let { sources.markFailed(it) }
        val ranked = when (val outcome = sources.sources(request.target)) {
            is Outcome.Ok -> outcome.value
            is Outcome.Unavailable -> {
                println("Could not find releases: ${outcome.service}: ${outcome.reason}")
                return PlayResult.Failed(PlayFailure.Unreachable(outcome.service))
            }
        }
        val candidates = when (val chosen = request.sourceId) {
            null -> {
                val preferred = ranked.firstOrNull { it.id == request.preferredSourceId && !it.previouslyFailed }
                val others = ranked.filterNot { it.previouslyFailed || it == preferred }
                (listOfNotNull(preferred) + others).take(MAX_ATTEMPTS)
            }
            else -> listOfNotNull(ranked.firstOrNull { it.id == chosen })
        }
        // The last failure that was not the release's fault, such as a Usenet server that would not answer.
        var unreachable: Outcome.Unavailable? = null
        val started = TimeSource.Monotonic.markNow()
        val playing = firstSuccess(
            candidates = candidates,
            parallelism = PARALLEL_ATTEMPTS,
            grace = BETTER_RELEASE_GRACE,
            keepStarting = { started.elapsedNow() < SEARCH_BUDGET },
            onUnavailable = { _, outcome -> if (outcome.service != DEAD_RELEASE) unreachable = outcome },
            attempt = ::attempt,
        )
        if (playing != null) {
            val [source, streamUrl] = playing
            println("Playing ${source.releaseName}")
            unavailable.clear(request.target)
            val audioCodes = languages.audioCodes(sources.originalLanguage(request.target))
            return PlayResult.Started(
                streamUrl = streamUrl,
                source = source,
                languageCodes = audioCodes,
                subtitleCodes = languages.subtitles.trackCodes,
                subtitlesAlways = languages.subtitlesAlways ||
                    audioCodes.isNotEmpty() && audioCodes.none { it in languages.subtitles.trackCodes },
            )
        }
        val failure = playFailure(
            releaseIds = ranked.map { it.id },
            dead = sources.failedIds(),
            unreachable = unreachable,
        )
        // Shown as unavailable until a later try finds a release that plays.
        if (failure == PlayFailure.NoReleases || failure is PlayFailure.NothingPlays && failure.left == 0) {
            unavailable.mark(request.target)
        }
        return PlayResult.Failed(failure)
    }

    /**
     * Whether [target] has a release that plays, from opening the best [MAX_CHECK_ATTEMPTS] in turn without streaming.
     * Releases found dead are remembered, so a later check goes on to others.
     */
    // ponytail: with several indexers, one that is down counts as having no releases, as it does in [play].
    suspend fun check(target: PlayTarget): Playability {
        val ranked = when (val outcome = sources.sources(target)) {
            is Outcome.Ok -> outcome.value
            is Outcome.Unavailable -> return Playability.UNKNOWN
        }

        var unreachable = false
        for (source in ranked.filterNot { it.previouslyFailed }.take(MAX_CHECK_ATTEMPTS)) {
            when (val opened = withTimeoutOrNull(CHECK_ATTEMPT_TIMEOUT) { open(source) }) {
                is Outcome.Ok -> return Playability.PLAYS
                is Outcome.Unavailable -> if (opened.service != DEAD_RELEASE) unreachable = true
                null -> unreachable = true
            }
        }
        return if (unreachable) Playability.UNKNOWN else Playability.NOTHING_PLAYS
    }

    /** See [nzbcast.api.NzbCore.chooseTracks]. */
    suspend fun chooseTracks(
        target: PlayTarget,
        media: ProbedMedia,
    ): TrackChoice? = chooseTracks(
        media = media,
        audioCodes = languages.audioCodes(sources.originalLanguage(target)),
        subtitleCodes = languages.subtitles.trackCodes,
        subtitlesAlways = languages.subtitlesAlways,
    )

    /** Opens [source] and registers its stream, for the stream's address. */
    private suspend fun attempt(source: Source): Outcome<String> = when (val opened = open(source)) {
        is Outcome.Ok -> Outcome.Ok("$streamBaseUrl/stream/${streams.register(opened.value)}")
        is Outcome.Unavailable -> opened
    }

    /**
     * Only a release that will never play (see [DeadReason]) is marked failed. An unreachable provider or indexer
     * says nothing about the release, so it stays eligible.
     */
    private suspend fun open(source: Source): Outcome<UsenetFile> = try {
        val item = sources.item(source.id) ?: error("Unknown source")
        val nzb = Nzb.parse(sources.nzb(item))
        // An indexer at its limit answers with an error in place of the NZB, which says nothing about the release.
        if (nzb.files.isEmpty()) {
            println("Release ${source.releaseName} could not be fetched from the indexer: no files in its NZB")
            return Outcome.Unavailable(
                service = UpstreamService.INDEXER,
                reason = "No files in the NZB",
            )
        }
        when (val opened = usenet.open(nzb)) {
            is OpenResult.Ready -> Outcome.Ok(opened.file)
            is OpenResult.Dead -> {
                sources.markFailed(source.id)
                println("Release ${source.releaseName} is dead: ${opened.reason.description(usenetServers)}")
                Outcome.Unavailable(
                    service = DEAD_RELEASE,
                    reason = opened.reason.description(usenetServers),
                )
            }
            is OpenResult.Unavailable -> {
                val reason = opened.cause.redactedMessage()
                println("Release ${source.releaseName} could not open: $reason")
                Outcome.Unavailable(
                    service = UpstreamService.USENET,
                    reason = reason,
                )
            }
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        val reason = exception.redactedMessage()
        println("Release ${source.releaseName} could not be fetched from the indexer: $reason")
        Outcome.Unavailable(
            service = UpstreamService.INDEXER,
            reason = reason,
        )
    }
}

/**
 * Runs [attempt] on up to [parallelism] candidates at once, in list order (best first), and returns the best that
 * succeeds with its value, cancelling the others. A failure starts the next candidate while [keepStarting] holds.
 * Once one succeeds, better candidates still running get up to [grace] to succeed too; nothing new starts meanwhile.
 * The callbacks run one at a time on the caller's coroutine, so they may touch plain state.
 */
internal suspend fun <T, R> firstSuccess(
    candidates: List<T>,
    parallelism: Int,
    grace: Duration,
    keepStarting: () -> Boolean,
    onStarted: (T) -> Unit = {},
    onUnavailable: (T, Outcome.Unavailable) -> Unit,
    attempt: suspend (T) -> Outcome<R>,
): Pair<T, R>? = coroutineScope {
    val finished = Channel<Pair<IndexedValue<T>, Outcome<R>>>(Channel.UNLIMITED)
    val waiting = ArrayDeque(candidates.withIndex().toList())
    val running = mutableSetOf<Int>()
    fun startNext() {
        val candidate = waiting.removeFirstOrNull() ?: return
        onStarted(candidate.value)
        running += candidate.index
        launch { finished.send(candidate to attempt(candidate.value)) }
    }
    repeat(parallelism) { startNext() }
    var best: Pair<IndexedValue<T>, R>? = null
    fun bestIndex() = best?.first?.index ?: Int.MAX_VALUE
    suspend fun takeResult() {
        val [candidate, outcome] = finished.receive()
        running -= candidate.index
        when (outcome) {
            is Outcome.Ok -> if (candidate.index < bestIndex()) best = candidate to outcome.value
            is Outcome.Unavailable -> {
                onUnavailable(candidate.value, outcome)
                if (best == null && keepStarting()) startNext()
            }
        }
    }
    while (best == null && running.isNotEmpty()) takeResult()
    withTimeoutOrNull(grace) {
        while (running.any { it < bestIndex() }) takeResult()
    }
    coroutineContext.cancelChildren()
    best?.let { [candidate, value] -> candidate.value to value }
}

/** Why nothing played, given every release found, those known [dead], and what last could not be reached. */
internal fun playFailure(
    releaseIds: List<String>,
    dead: Set<String>,
    unreachable: Outcome.Unavailable?,
): PlayFailure = when {
    releaseIds.isEmpty() -> PlayFailure.NoReleases
    unreachable != null -> PlayFailure.Unreachable(unreachable.service)
    else -> PlayFailure.NothingPlays(
        dead = releaseIds.count { it in dead },
        left = releaseIds.count { it !in dead },
    )
}

private fun DeadReason.description(servers: Int): String = when (this) {
    DeadReason.MissingArticles -> if (servers == 1) {
        "Articles missing from the provider"
    } else {
        "Articles missing from all $servers Usenet servers"
    }
    DeadReason.NoVideo -> "No video in the release"
    DeadReason.CompressedRar -> "Compressed RAR"
    DeadReason.EncryptedRar -> "Encrypted RAR"
    DeadReason.UnknownVolumeOrder -> "RAR volumes numbered out of order"
    is DeadReason.Incomplete -> "Release holds $haveBytes of $needBytes bytes"
}
