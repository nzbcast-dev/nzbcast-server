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
import nzbcast.server.catalog.Region
import nzbcast.server.catalog.TrendingSource
import nzbcast.server.parseEnabled
import nzbcast.server.sources.MaxQuality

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
    val trendingSources = submittedForm?.trendingSourcesOrNull()
        ?: TrendingSource.fromSetting(savedValues[KEY_NZBCAST_TRENDING_SOURCES])

    div(SettingsHtml.Css.TAB_PANEL) {
        id = SettingsHtml.Id.panel(SettingsSection.CATALOG)
        attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.TABPANEL
        attributes[SettingsHtml.Attr.DATA_TAB_PANEL] = SettingsSection.CATALOG.id
        if (!active) attributes[SettingsHtml.Attr.HIDDEN] = ""

        section {
            h2 { +"Catalog & Metadata" }
            p(SettingsHtml.Css.MUTED) { +"Titles, artwork, and ratings from TMDB and OMDb." }
            div(SettingsHtml.Css.FIELDS) {
                secretField(
                    name = KEY_TMDB_READ_TOKEN,
                    label = "TMDB read access token",
                    hasSaved = hasSavedTmdbToken,
                    required = true,
                    hint = "From themoviedb.org: Settings, API, \"API Read Access Token\".",
                    errors = validation?.errorsForField(KEY_TMDB_READ_TOKEN).orEmpty(),
                    testAction = {
                        inlineTestAction(
                            buttonId = SettingsHtml.Id.TEST_TMDB,
                            testKind = SettingsHtml.Doc.TEST_KIND_TMDB,
                            resultId = SettingsHtml.Id.TEST_RESULT_TMDB,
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
                            buttonId = SettingsHtml.Id.TEST_OMDB,
                            testKind = SettingsHtml.Doc.TEST_KIND_OMDB,
                            resultId = SettingsHtml.Id.TEST_RESULT_OMDB,
                        )
                    },
                )
            }
        }

        section {
            h2 { +"Trending" }
            p(SettingsHtml.Css.MUTED) {
                +"What is popular now, from the services you pick, as offered in your region."
            }
            div(SettingsHtml.Css.FIELDS) {
                selectField(
                    name = KEY_NZBCAST_REGION,
                    label = "Region",
                    selectedValue = Region.fromSetting(scalar(KEY_NZBCAST_REGION)).code,
                    choices = REGION_CHOICES,
                    errors = validation?.errorsForField(KEY_NZBCAST_REGION).orEmpty(),
                )
                checkboxGroupField(
                    name = KEY_NZBCAST_TRENDING_SOURCES,
                    label = "Services",
                    selectedValues = trendingSources.map { it.code }.toSet(),
                    choices = TRENDING_SOURCE_CHOICES,
                    errors = validation?.errorsForField(KEY_NZBCAST_TRENDING_SOURCES).orEmpty(),
                )
            }
        }

        section {
            h2 { +"Playback" }
            p(SettingsHtml.Css.MUTED) {
                +"Audio preference also picks releases dubbed in that language. Subtitles show whenever the audio "
                +"is in another language. Releases at or below max quality rank highest."
            }
            div(SettingsHtml.Css.FIELDS) {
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
                val prewarmClasses =
                    "${SettingsHtml.Css.FIELD_GROUP} ${SettingsHtml.Css.span(6)} ${SettingsHtml.Css.CHECKBOX_FIELD}"
                div(prewarmClasses) {
                    hiddenInput(name = KEY_NZBCAST_PREWARM_NEXT_EPISODE) { value = SettingsHtml.Doc.BOOL_FALSE }
                    label(SettingsHtml.Css.CHECKBOX_ROW) {
                        htmlFor = KEY_NZBCAST_PREWARM_NEXT_EPISODE
                        checkBoxInput(name = KEY_NZBCAST_PREWARM_NEXT_EPISODE) {
                            id = KEY_NZBCAST_PREWARM_NEXT_EPISODE
                            value = SettingsHtml.Doc.BOOL_TRUE
                            checked = prewarmNextEpisode
                        }
                        span { +"Pre-warm next episode search" }
                    }
                    span(SettingsHtml.Css.HINT) {
                        +"Search indexers for the next episode near the end of playback so auto-play starts faster."
                    }
                }
            }
        }
    }
}
