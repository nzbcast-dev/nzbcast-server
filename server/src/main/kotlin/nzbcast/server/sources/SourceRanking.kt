package nzbcast.server.sources

import nzbcast.shared.Source
import java.time.Duration
import java.time.ZonedDateTime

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

// Several audio tracks, English usually among them; track selection picks it, though the default track may be another.
private val MULTI_LANGUAGE = Regex("""(?i)\b(MULTi|DUAL)\b""")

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
