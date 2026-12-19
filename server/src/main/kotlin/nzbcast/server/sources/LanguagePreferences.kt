package nzbcast.server.sources

/**
 * The household's language settings. [audio] picks and ranks releases; null plays each title in its original
 * language. Subtitles in [subtitles] show when the audio is in another language, or always when [subtitlesAlways];
 * forced ones (signs) show either way.
 */
data class LanguagePreferences(
    val audio: Language?,
    val subtitles: Language,
    val subtitlesAlways: Boolean,
) {
    /** The track codes of the audio to play a title in, given its [originalLanguage] (TMDB's ISO 639-1 code). */
    fun audioCodes(originalLanguage: String?): List<String> = audio?.trackCodes ?: trackCodes(originalLanguage ?: "en")
}
