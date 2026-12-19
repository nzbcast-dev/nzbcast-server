package nzbcast.server.playback

import nzbcast.api.MediaTrack
import nzbcast.api.ProbedMedia
import nzbcast.api.TrackChoice

private val DUBTITLE_TITLE = Regex("""(?i)\bdubtitles?\b""")

/**
 * The tracks to start [media] on: audio in [audioCodes] (any, when empty), and full subtitles in [subtitleCodes]
 * when the audio is in another language or [subtitlesAlways]; otherwise forced subtitles (signs), if any. Null when
 * the audio is missing, or full subtitles are needed for another language and missing. Untagged tracks count as a
 * match, so a good release with lazy tags still plays.
 */
internal fun chooseTracks(
    media: ProbedMedia,
    audioCodes: List<String>,
    subtitleCodes: List<String>,
    subtitlesAlways: Boolean,
): TrackChoice? {
    val audio = media.audio.firstOrNull { it.isIn(audioCodes) }
        ?: media.audio.firstOrNull { it.isUntagged() || audioCodes.isEmpty() }
        ?: return null
    val foreignAudio = audioCodes.isNotEmpty() && audioCodes.none { it in subtitleCodes }
    val full = media.subtitles.filterNot { it.forced || it.commentary }
    val fullSubtitle = full.filter { it.isIn(subtitleCodes) }.bestFullSubtitle()
        ?: full.filter { it.isUntagged() }.bestFullSubtitle()
    if (foreignAudio && fullSubtitle == null) return null

    val subtitle = if (foreignAudio || subtitlesAlways) {
        fullSubtitle
    } else {
        media.subtitles.firstOrNull {
            it.forced && !it.commentary && (it.isIn(subtitleCodes) || it.isIn(audioCodes))
        }
    }
    return TrackChoice(
        audioIndex = audio.index,
        subtitleIndex = subtitle?.index,
    )
}

/** Prefers regular dialogue over dubtitles and hearing-impaired (SDH/CC) tracks, preserving container order on ties. */
private fun List<MediaTrack.Subtitle>.bestFullSubtitle(): MediaTrack.Subtitle? =
    minByOrNull { it.fullSubtitleRank() }

private fun MediaTrack.Subtitle.fullSubtitleRank(): Int = when {
    hearingImpaired -> 2
    title.isDubtitleTitle() -> 1
    else -> 0
}

private fun String?.isDubtitleTitle(): Boolean =
    !isNullOrBlank() && DUBTITLE_TITLE.containsMatchIn(this)

private fun MediaTrack.isIn(codes: List<String>) = language?.lowercase() in codes

private fun MediaTrack.isUntagged() = language == null || language.equals("und", ignoreCase = true)
