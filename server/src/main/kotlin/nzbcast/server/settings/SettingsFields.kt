package nzbcast.server.settings

import nzbcast.server.sources.Language
import nzbcast.server.sources.MaxQuality

internal val AUDIO_LANGUAGE_CHOICES: List<Pair<String, String>> =
    listOf("" to "Original language") + Language.entries.map { it.code to it.label }

internal val SUBTITLE_LANGUAGE_CHOICES: List<Pair<String, String>> =
    listOf("" to "Same as audio (or English)") + Language.entries.map { it.code to it.label }

internal val SUBTITLE_MODE_CHOICES: List<Pair<String, String>> = listOf(
    "" to "When the audio is in another language",
    ALWAYS_SUBTITLE_MODE to "Always",
)

internal val MAX_QUALITY_CHOICES: List<Pair<String, String>> = MaxQuality.entries.map { quality ->
    val label = if (quality == MaxQuality.DEFAULT) "${quality.label} (default)" else quality.label
    quality.code to label
}
