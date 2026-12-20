package nzbcast.server.settings

import nzbcast.server.sources.Language

internal val AUDIO_LANGUAGE_CHOICES: List<Pair<String, String>> =
    listOf("" to "Original language") + Language.entries.map { it.code to it.label }

internal val SUBTITLE_LANGUAGE_CHOICES: List<Pair<String, String>> =
    listOf("" to "Same as audio (or English)") + Language.entries.map { it.code to it.label }

internal val SUBTITLE_MODE_CHOICES: List<Pair<String, String>> = listOf(
    "" to "When the audio is in another language",
    ALWAYS_SUBTITLE_MODE to "Always",
)
