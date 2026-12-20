package nzbcast.server.settings

import io.ktor.http.Parameters
import kotlinx.html.FlowContent
import kotlinx.html.checkBoxInput
import kotlinx.html.div
import kotlinx.html.h2
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.label
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import nzbcast.server.parseEnabled
import nzbcast.server.sources.MaxQuality

private const val TEST_KIND_TMDB = "tmdb"
private const val TEST_KIND_OMDB = "omdb"

internal fun FlowContent.catalogPanel(
    savedValues: Map<String, String>,
    submittedForm: Parameters?,
    scalar: (String) -> String,
    isChecked: (String) -> Boolean,
    validation: SettingsValidationResult?,
    active: Boolean,
) {
    val hasSavedTmdbToken = !savedValues[KEY_TMDB_READ_TOKEN].isNullOrBlank()
    val hasSavedOmdbKey = !savedValues[KEY_OMDB_API_KEY].isNullOrBlank()
    val clearOmdbKey = KEY_OMDB_API_KEY.clearKey()
    val prewarmNextEpisode = submittedForm?.booleanOrNull(KEY_NZBCAST_PREWARM_NEXT_EPISODE)
        ?: savedValues[KEY_NZBCAST_PREWARM_NEXT_EPISODE].parseEnabled()

    div("tab-panel") {
        id = "panel-${SettingsSection.CATALOG.id}"
        attributes["role"] = "tabpanel"
        attributes["data-tab-panel"] = SettingsSection.CATALOG.id
        if (!active) attributes["hidden"] = ""

        section {
            h2 { +"Catalog & Metadata" }
            p("muted") { +"Titles, artwork, and ratings from TMDB and OMDb." }
            div("fields") {
                secretField(
                    name = KEY_TMDB_READ_TOKEN,
                    label = "TMDB read access token",
                    hasSaved = hasSavedTmdbToken,
                    required = true,
                    hint = "From themoviedb.org: Settings, API, \"API Read Access Token\".",
                    errors = validation?.errorsForField(KEY_TMDB_READ_TOKEN).orEmpty(),
                    testAction = {
                        inlineTestAction(
                            buttonId = "test-tmdb",
                            testKind = TEST_KIND_TMDB,
                            resultId = "test-result-tmdb",
                        )
                    },
                )
                secretField(
                    name = KEY_OMDB_API_KEY,
                    label = "OMDb API key",
                    hasSaved = hasSavedOmdbKey,
                    required = false,
                    hint = "Optional. Adds Rotten Tomatoes ratings.",
                    errors = validation?.errorsForField(KEY_OMDB_API_KEY).orEmpty(),
                    clearName = if (hasSavedOmdbKey) clearOmdbKey else null,
                    clearChecked = isChecked(clearOmdbKey),
                    testAction = {
                        inlineTestAction(
                            buttonId = "test-omdb",
                            testKind = TEST_KIND_OMDB,
                            resultId = "test-result-omdb",
                        )
                    },
                )
            }
        }

        section {
            h2 { +"Playback" }
            p("muted") {
                +"Audio preference also picks releases dubbed in that language. Subtitles show whenever the audio "
                +"is in another language. Releases at or below max quality rank highest."
            }
            div("fields") {
                selectField(
                    name = KEY_NZBCAST_LANGUAGE,
                    label = "Audio",
                    selectedValue = scalar(KEY_NZBCAST_LANGUAGE),
                    choices = AUDIO_LANGUAGE_CHOICES,
                    columns = 3,
                    errors = validation?.errorsForField(KEY_NZBCAST_LANGUAGE).orEmpty(),
                )
                selectField(
                    name = KEY_NZBCAST_SUBTITLE_LANGUAGE,
                    label = "Subtitles in",
                    selectedValue = scalar(KEY_NZBCAST_SUBTITLE_LANGUAGE),
                    choices = SUBTITLE_LANGUAGE_CHOICES,
                    columns = 3,
                    errors = validation?.errorsForField(KEY_NZBCAST_SUBTITLE_LANGUAGE).orEmpty(),
                )
                selectField(
                    name = KEY_NZBCAST_SUBTITLES,
                    label = "Show subtitles",
                    selectedValue = scalar(KEY_NZBCAST_SUBTITLES),
                    choices = SUBTITLE_MODE_CHOICES,
                    columns = 3,
                    errors = validation?.errorsForField(KEY_NZBCAST_SUBTITLES).orEmpty(),
                )
                selectField(
                    name = KEY_NZBCAST_MAX_QUALITY,
                    label = "Max video quality",
                    selectedValue = MaxQuality.fromSetting(scalar(KEY_NZBCAST_MAX_QUALITY)).code,
                    choices = MAX_QUALITY_CHOICES,
                    columns = 3,
                    errors = validation?.errorsForField(KEY_NZBCAST_MAX_QUALITY).orEmpty(),
                )
                div("field-group span6 checkbox-field") {
                    hiddenInput(name = KEY_NZBCAST_PREWARM_NEXT_EPISODE) { value = "false" }
                    label("checkbox-row") {
                        htmlFor = KEY_NZBCAST_PREWARM_NEXT_EPISODE
                        checkBoxInput(name = KEY_NZBCAST_PREWARM_NEXT_EPISODE) {
                            id = KEY_NZBCAST_PREWARM_NEXT_EPISODE
                            value = "true"
                            checked = prewarmNextEpisode
                        }
                        span { +"Pre-warm next episode search" }
                    }
                    span("hint") {
                        +"Search indexers for the next episode near the end of playback so auto-play starts faster."
                    }
                }
            }
        }
    }
}
