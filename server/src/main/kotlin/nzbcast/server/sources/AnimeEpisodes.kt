package nzbcast.server.sources

import nzbcast.server.catalog.TmdbDetail
import nzbcast.server.catalog.TmdbEpisodeGroup

private const val PRODUCTION_GROUP = 6
private const val TV_GROUP = 7

/** S01E08, and S22E1100 where the episode is already absolute. */
private val SEASON_EPISODE = Regex("""(?i)\bS(\d{1,2})E(\d{1,4})\b""")

/** A dash-separated episode number like " - 1100" or "-1100", ahead of a space, bracket, version or the end. */
private val DASH_NUMBER = Regex("""-\s?(\d{2,4})(?:v\d)?(?=[\s\[(]|$)""")

/** Several episodes in one release, which plays as one video: "Batch", "01-12", "01 ~ 12". */
private val EPISODE_RANGE = Regex("""(?i)\bbatch\b|\b\d{2,4}\s?[-~]\s?\d{2,4}\b""")

/** The episode's number counted from the first, across TMDB's regular seasons. */
internal fun TmdbDetail.absoluteEpisode(
    season: Int,
    episode: Int,
): Int = seasons
    .filter { it.seasonNumber in 1 until season }
    .sumOf { it.episodeCount } + episode

/** A leading group tag, "[GroupA]", or other words in brackets, "(1080p)". */
private val BRACKETED = Regex("""\[[^\]]*]|\([^)]*\)""")

private val NOT_A_WORD = Regex("""[^\p{L}\p{N}]+""")

/**
 * Whether a release title names this one episode, by season and episode or by its absolute number. A number after a
 * dash counts only when the title has no season and episode and the words before it are [showName]: "Example Show S2 -
 * 12" is another season, "Sample Show Sequel - 105" another show.
 */
internal fun namesEpisode(
    title: String,
    showName: String,
    season: Int,
    episode: Int,
    absolute: Int,
): Boolean {
    if (EPISODE_RANGE.containsMatchIn(title)) return false

    val seasonEpisodes = SEASON_EPISODE.findAll(title).toList()
    if (seasonEpisodes.isNotEmpty()) {
        return seasonEpisodes.any { match ->
            val [releaseSeason, releaseEpisode] = match.destructured
            val number = releaseEpisode.toInt()
            // An absolute number in any season ("S22E1100"), unless it is also the episode's number in its season:
            // then S02E18 is another season's 18th episode, not this one.
            (number == absolute && absolute != episode) || (releaseSeason.toInt() == season && number == episode)
        }
    }
    return DASH_NUMBER.findAll(title).any { match ->
        match.groupValues[1].toInt() == absolute && words(title.substring(0, match.range.first)) == words(showName)
    }
}

/** A name's words in lower case, without brackets or punctuation: "[GroupA] Alpha:Beta" is "alpha beta". */
private fun words(name: String): String = name
    .replace(BRACKETED, " ")
    .replace("'", "")
    .lowercase()
    .split(NOT_A_WORD)
    .filter { it.isNotEmpty() }
    .joinToString(" ")

/** The ordering releases number seasons by: a TV group, else a production group called seasons. */
internal fun List<TmdbEpisodeGroup>.releaseOrdering(): TmdbEpisodeGroup? = firstOrNull { it.type == TV_GROUP }
    ?: firstOrNull { it.type == PRODUCTION_GROUP && it.name.contains("season", ignoreCase = true) }

/**
 * Where TMDB's [season] and [episode] fall in this ordering, as (season, episode): for example S01E25 mapping to
 * S02E01. A group's order is its season. Null when the ordering leaves the episode out, puts it in Specials, or
 * numbers it the same.
 */
internal fun TmdbEpisodeGroup.releaseNumber(
    season: Int,
    episode: Int,
): Pair<Int, Int>? = groups.filterNot { it.name.equals("Specials", ignoreCase = true) }.firstNotNullOfOrNull { group ->
    val position = group.episodes
        .sortedBy { it.order }
        .indexOfFirst { it.seasonNumber == season && it.episodeNumber == episode }
    (group.order to position + 1).takeIf { position >= 0 }
}?.takeIf { it != (season to episode) }
