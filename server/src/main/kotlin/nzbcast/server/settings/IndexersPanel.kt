package nzbcast.server.settings

import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.TEMPLATE
import kotlinx.html.attributesMapOf
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.h2
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.visit
import nzbcast.shared.IndexerStatus

internal fun FlowContent.indexersPanel(
    savedValues: Map<String, String>,
    indexers: List<IndexerFormRow>,
    validation: SettingsValidationResult?,
    indexerStatus: IndexerStatus?,
    active: Boolean,
) {
    div(SettingsHtml.Css.TAB_PANEL) {
        id = SettingsHtml.Id.panel(SettingsSection.INDEXERS)
        attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.TABPANEL
        attributes[SettingsHtml.Attr.DATA_TAB_PANEL] = SettingsSection.INDEXERS.id
        if (!active) attributes[SettingsHtml.Attr.HIDDEN] = ""

        section {
            div(SettingsHtml.Css.SECTION_HEAD) {
                div {
                    h2 { +"Newznab Indexers" }
                    p(SettingsHtml.Css.MUTED) {
                        +"Searched in priority order. Any standard Newznab indexer API works."
                    }
                }
            }
            hiddenInput(name = SettingsValidator.INDEXERS_MANAGED_MARKER) { value = FLAG_TRUE }
            fieldErrorSpan(
                fieldName = INDEXERS_ERROR_FIELD,
                errors = validation?.errorsForField(INDEXERS_ERROR_FIELD).orEmpty(),
                elementId = SettingsHtml.Id.INDEXERS_LIST_ERROR,
            )
            div(SettingsHtml.Css.CARD_LIST) {
                id = SettingsHtml.Id.INDEXER_LIST
                indexers.forEachIndexed { index, row ->
                    indexerCard(
                        displayPosition = index + 1,
                        row = row,
                        savedValues = savedValues,
                        validation = validation,
                        initialStatus = if (index == 0) indexerStatus else null,
                    )
                }
            }
            TEMPLATE(
                initialAttributes = attributesMapOf(
                    key = SettingsHtml.Attr.ID,
                    value = SettingsHtml.Id.INDEXER_TEMPLATE,
                ),
                consumer = consumer,
            ).visit {
                indexerCard(
                    displayPosition = 1,
                    row = IndexerFormRow(
                        slot = 0,
                        sourceSlot = null,
                    ),
                    savedValues = emptyMap(),
                    validation = null,
                    initialStatus = null,
                    isTemplate = true,
                )
            }
            div(SettingsHtml.Css.ADD_ROW) {
                button(
                    classes = SettingsHtml.Css.BUTTON_ACCENT,
                    type = ButtonType.button,
                ) {
                    id = SettingsHtml.Id.ADD_INDEXER
                    +"+ Add Indexer"
                }
            }
        }
    }
}

private fun FlowContent.indexerCard(
    displayPosition: Int,
    row: IndexerFormRow,
    savedValues: Map<String, String>,
    validation: SettingsValidationResult?,
    initialStatus: IndexerStatus?,
    isTemplate: Boolean = false,
) {
    val slot = if (isTemplate) 0 else row.slot
    val prefix = if (isTemplate) "" else indexerPrefix(slot)
    val hasSavedKey = !isTemplate && row.sourceSlot?.let { source ->
        savedValues[
            indexerKey(
                slot = source,
                suffix = SUFFIX_API_KEY,
            ),
        ]
    }?.isNotBlank() == true
    val savedUrl = row.sourceSlot?.takeUnless { isTemplate }?.let { source ->
        savedValues[
            indexerKey(
                slot = source,
                suffix = SUFFIX_URL,
            ),
        ]?.trim()
    }.orEmpty()
    val cardTitle = row.name.trim().ifEmpty { row.url.trim().ifEmpty { "Indexer #$displayPosition" } }

    div(SettingsHtml.Css.ITEM_CARD) {
        attributes[SettingsHtml.Attr.DATA_INDEXER_CARD] = ""
        attributes[SettingsHtml.Attr.DATA_SAVED_HAS_KEY] = if (hasSavedKey) FLAG_TRUE else FLAG_FALSE
        attributes[SettingsHtml.Attr.DATA_SAVED_URL] = savedUrl

        hiddenInput {
            attributes[SettingsHtml.Attr.DATA_PART] = SUFFIX_SOURCE_SLOT
            if (!isTemplate) name = "$prefix$SUFFIX_SOURCE_SLOT"
            value = row.sourceSlot?.toString().orEmpty()
        }

        cardHeader(
            displayPosition = displayPosition,
            cardTitle = cardTitle,
            removeAttribute = SettingsHtml.Attr.DATA_REMOVE_INDEXER,
        )

        div(SettingsHtml.Css.FIELDS) {
            cardTextField(
                prefix = prefix,
                part = SUFFIX_NAME,
                label = "Name",
                value = row.name,
                placeholder = "Optional display name (e.g. Main)",
                columns = 3,
                required = false,
                isTemplate = isTemplate,
                errors = if (isTemplate) emptyList() else validation?.errorsForField("$prefix$SUFFIX_NAME").orEmpty(),
            )
            cardTextField(
                prefix = prefix,
                part = SUFFIX_TIMEOUT,
                label = "Timeout (seconds)",
                value = row.timeout,
                placeholder = DEFAULT_INDEXER_TIMEOUT_SECONDS.toString(),
                hint = "$MIN_INDEXER_TIMEOUT_SECONDS to $MAX_INDEXER_TIMEOUT_SECONDS seconds.",
                columns = 3,
                required = false,
                numeric = true,
                isTemplate = isTemplate,
                errors = if (isTemplate) {
                    emptyList()
                } else {
                    validation?.errorsForField("$prefix$SUFFIX_TIMEOUT").orEmpty()
                },
            )
            cardTextField(
                prefix = prefix,
                part = SUFFIX_URL,
                label = "API address",
                value = row.url,
                placeholder = "https://indexer.example/api",
                hint = "Usually ends in /api.",
                columns = 6,
                required = true,
                isTemplate = isTemplate,
                errors = if (isTemplate) emptyList() else validation?.errorsForField("$prefix$SUFFIX_URL").orEmpty(),
            )
            cardSecretField(
                prefix = prefix,
                part = SUFFIX_API_KEY,
                clearPart = PART_CLEAR_API_KEY,
                clearName = "$prefix$SUFFIX_API_KEY".clearKey(),
                label = "API key",
                hasSaved = hasSavedKey,
                clearChecked = row.clearApiKey,
                required = true,
                hint = "On the indexer's site, in your profile or account page.",
                columns = 4,
                isTemplate = isTemplate,
                errors = if (isTemplate) {
                    emptyList()
                } else {
                    validation?.errorsForField("$prefix$SUFFIX_API_KEY").orEmpty()
                },
            )
            cardCheckboxField(
                prefix = prefix,
                part = SUFFIX_ENABLED,
                label = "Enabled",
                checked = row.enabled,
                columns = 2,
                isTemplate = isTemplate,
            )
        }

        cardFooter(testAttributeName = SettingsHtml.Attr.DATA_TEST_INDEXER)
        initialStatus?.let { indexerStatus(it) }
    }
}

private fun FlowContent.indexerStatus(status: IndexerStatus) {
    when (status) {
        is IndexerStatus.Working -> p(SettingsHtml.Css.STATUS_WORKING) {
            +"Connected to ${status.name}. The key works."
        }
        is IndexerStatus.Failed -> p(SettingsHtml.Css.STATUS_FAILED) {
            +"Indexer check failed: ${status.reason}"
        }
    }
}
