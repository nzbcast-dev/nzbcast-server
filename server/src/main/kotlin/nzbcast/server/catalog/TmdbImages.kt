package nzbcast.server.catalog

import kotlinx.serialization.Serializable

@Serializable
data class TmdbImages(
    val logos: List<TmdbImage> = emptyList(),
) {
    /**
     * TMDB lists logos best-voted first: the best English one, else the best one without words in a language. SVG
     * logos are asked for as PNG, which TMDB renders on request and the TV can decode.
     */
    fun logoPath(): String? = (logos.firstOrNull { it.language == "en" } ?: logos.firstOrNull { it.language == null })
        ?.filePath
        ?.replace(Regex("\\.svg$"), ".png")
}
