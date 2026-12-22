package nzbcast.server.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.catalog.TrendingTitles
import nzbcast.server.library.PlayabilityStore
import nzbcast.server.logs.redactedMessage
import nzbcast.shared.MediaType
import nzbcast.shared.PlayTarget
import nzbcast.shared.TitleSummary
import nzbcast.shared.TrendingList
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/** Leaves the services to viewers opening their apps after a restart. */
private val START_DELAY = 1.minutes
private val ROUND_INTERVAL = 1.days

/**
 * Tests that trending titles play, one at a time in the background, so [TrendingTitles] can leave out those that do
 * not. A show is tested by its latest episode, then its first: a new episode may have no release yet.
 */
class PlayabilityCheck(
    private val trending: TrendingTitles,
    private val tmdb: TmdbClient,
    private val store: PlayabilityStore,
    private val check: suspend (PlayTarget) -> Playability,
) {
    /** Runs a round a day until cancelled. */
    suspend fun run() {
        delay(START_DELAY)
        while (true) {
            TrendingList.entries.forEach { list -> logFailure("trending") { checkAll(list) } }
            delay(ROUND_INTERVAL)
        }
    }

    /** Checks every title in [list] that is due, including those that move up as others are left out. */
    internal suspend fun checkAll(list: TrendingList) {
        val checked = mutableSetOf<Int>()

        while (true) {
            val recent = store.recentlyChecked(list.type)
            val title = trending.candidates(list)
                .firstOrNull { it.tmdbId !in recent && it.tmdbId !in checked }
                ?: return
            checked += title.tmdbId

            val playability = logFailure(title.name) { playability(title) } ?: Playability.UNKNOWN
            println("Checked that ${title.name} plays: $playability")

            // Unknown keeps the last answer.
            if (playability != Playability.UNKNOWN) {
                store.record(
                    type = list.type,
                    tmdbId = title.tmdbId,
                    plays = playability == Playability.PLAYS,
                )
            }
        }
    }

    private suspend fun playability(title: TitleSummary): Playability {
        val results = mutableListOf<Playability>()

        for (target in targets(title)) {
            val result = check(target)
            if (result == Playability.PLAYS) return result
            results += result
        }

        return if (results.isNotEmpty() && results.all { it == Playability.NOTHING_PLAYS }) {
            Playability.NOTHING_PLAYS
        } else {
            Playability.UNKNOWN
        }
    }

    private suspend fun targets(title: TitleSummary): List<PlayTarget> {
        if (title.type == MediaType.MOVIE) return listOf(PlayTarget.Movie(title.tmdbId))

        val latest = tmdb.show(title.tmdbId).lastEpisodeToAir ?: return emptyList()
        return listOf(
            PlayTarget.Episode(
                tmdbId = title.tmdbId,
                season = latest.seasonNumber,
                episode = latest.episodeNumber,
            ),
            PlayTarget.Episode(
                tmdbId = title.tmdbId,
                season = 1,
                episode = 1,
            ),
        ).distinct()
    }

    /** Null when [block] fails, so one title or round does not end the rest. */
    private suspend fun <T> logFailure(
        what: String,
        block: suspend () -> T,
    ): T? = try {
        block()
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        println("Could not check that $what plays: ${exception.redactedMessage()}")
        null
    }
}
