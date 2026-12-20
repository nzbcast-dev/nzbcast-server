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
    div("tab-panel") {
        id = "panel-${SettingsSection.INDEXERS.id}"
        attributes["role"] = "tabpanel"
        attributes["data-tab-panel"] = SettingsSection.INDEXERS.id
        if (!active) attributes["hidden"] = ""

        section {
            div("section-head") {
                div {
                    h2 { +"Newznab Indexers" }
                    p("muted") {
                        +"Searched in priority order. Any Newznab indexer works, such as NZBgeek, NZBFinder, "
                        +"DrunkenSlug, or NZBPlanet."
                    }
                }
            }
            hiddenInput(name = SettingsValidator.INDEXERS_MANAGED_MARKER) { value = FLAG_TRUE }
            fieldErrorSpan(
                fieldName = INDEXERS_ERROR_FIELD,
                errors = validation?.errorsForField(INDEXERS_ERROR_FIELD).orEmpty(),
                elementId = "indexers-list-error",
            )
            div("card-list") {
                id = "indexer-list"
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
                    key = "id",
                    value = "indexer-template",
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
            div("add-row") {
                button(
                    classes = "button-accent",
                    type = ButtonType.button,
                ) {
                    id = "add-indexer"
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

    div("item-card") {
        attributes["data-indexer-card"] = ""
        attributes["data-saved-has-key"] = if (hasSavedKey) FLAG_TRUE else FLAG_FALSE
        attributes["data-saved-url"] = savedUrl

        hiddenInput {
            attributes["data-part"] = SUFFIX_SOURCE_SLOT
            if (!isTemplate) name = "$prefix$SUFFIX_SOURCE_SLOT"
            value = row.sourceSlot?.toString().orEmpty()
        }

        cardHeader(
            displayPosition = displayPosition,
            cardTitle = cardTitle,
            removeAttribute = "data-remove-indexer",
        )

        div("fields") {
            cardTextField(
                prefix = prefix,
                part = SUFFIX_NAME,
                label = "Name",
                value = row.name,
                placeholder = "Optional display name (e.g. NZBgeek)",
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
                placeholder = "https://api.nzbgeek.info/api",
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

        cardFooter(testAttributeName = "data-test-indexer")
        initialStatus?.let { indexerStatus(it) }
    }
}

private fun FlowContent.indexerStatus(status: IndexerStatus) {
    when (status) {
        is IndexerStatus.Working -> p("status working") { +"Connected to ${status.name}. The key works." }
        is IndexerStatus.Failed -> p("status failed") { +"Indexer check failed: ${status.reason}" }
    }
}
