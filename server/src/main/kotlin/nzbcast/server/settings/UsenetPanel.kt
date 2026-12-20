package nzbcast.server.settings

import io.ktor.http.Parameters
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.TEMPLATE
import kotlinx.html.attributesMapOf
import kotlinx.html.button
import kotlinx.html.checkBoxInput
import kotlinx.html.div
import kotlinx.html.h2
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.label
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.visit
import nzbcast.server.parseTls

private const val TEST_KIND_PRIMARY_USENET = "primary"

internal fun FlowContent.usenetPanel(
    savedValues: Map<String, String>,
    submittedForm: Parameters?,
    scalar: (String) -> String,
    isChecked: (String) -> Boolean,
    blocks: List<BlockFormRow>,
    validation: SettingsValidationResult?,
    active: Boolean,
) {
    val savedPassword = !savedValues[KEY_USENET_PASS].isNullOrBlank()
    val savedPort = savedValues[KEY_USENET_PORT]?.trim()?.toIntOrNull() ?: DEFAULT_USENET_PORT
    val primaryTls = submittedForm?.booleanOrNull(KEY_USENET_TLS)
        ?: savedValues[KEY_USENET_TLS].parseTls(port = savedPort)
    val clearUsenetPass = KEY_USENET_PASS.clearKey()

    div("tab-panel") {
        id = "panel-${SettingsSection.USENET.id}"
        attributes["role"] = "tabpanel"
        attributes["data-tab-panel"] = SettingsSection.USENET.id
        if (!active) attributes["hidden"] = ""

        section {
            h2 { +"Primary Usenet Provider" }
            p("muted") { +"Where releases stream from first." }
            div("fields") {
                textField(
                    name = KEY_USENET_HOST,
                    label = "Host",
                    value = scalar(KEY_USENET_HOST),
                    placeholder = "news.example.com",
                    columns = 4,
                    required = true,
                    errors = validation?.errorsForField(KEY_USENET_HOST).orEmpty(),
                )
                textField(
                    name = KEY_USENET_PORT,
                    label = "Port",
                    value = scalar(KEY_USENET_PORT),
                    placeholder = DEFAULT_USENET_PORT.toString(),
                    columns = 2,
                    numeric = true,
                    errors = validation?.errorsForField(KEY_USENET_PORT).orEmpty(),
                )
                textField(
                    name = KEY_USENET_USER,
                    label = "User",
                    value = scalar(KEY_USENET_USER),
                    placeholder = "Optional",
                    columns = 3,
                    errors = validation?.errorsForField(KEY_USENET_USER).orEmpty(),
                )
                secretField(
                    name = KEY_USENET_PASS,
                    label = "Password",
                    hasSaved = savedPassword,
                    required = false,
                    columns = 3,
                    errors = validation?.errorsForField(KEY_USENET_PASS).orEmpty(),
                    clearName = if (savedPassword) clearUsenetPass else null,
                    clearChecked = isChecked(clearUsenetPass),
                )
                textField(
                    name = KEY_USENET_CONNECTIONS,
                    label = "Connections",
                    value = scalar(KEY_USENET_CONNECTIONS),
                    placeholder = DEFAULT_USENET_CONNECTIONS.toString(),
                    hint = "Your plan's limit at most ($MIN_CONNECTIONS to $MAX_CONNECTIONS).",
                    columns = 3,
                    numeric = true,
                    errors = validation?.errorsForField(KEY_USENET_CONNECTIONS).orEmpty(),
                )
                div("field-group span3 checkbox-field") {
                    hiddenInput(name = KEY_USENET_TLS) { value = "false" }
                    label("checkbox-row") {
                        htmlFor = KEY_USENET_TLS
                        checkBoxInput(name = KEY_USENET_TLS) {
                            id = KEY_USENET_TLS
                            value = "true"
                            checked = primaryTls
                        }
                        span { +"Use TLS (recommended)" }
                    }
                    span("hint") { +"Port $DEFAULT_USENET_PORT uses TLS; port $PLAIN_NNTP_PORT uses plain NNTP." }
                }
            }
            cardFooter(
                testAttributeName = "data-test-usenet",
                testAttributeValue = TEST_KIND_PRIMARY_USENET,
                buttonId = "test-usenet-primary",
                resultId = "test-result-usenet-primary",
            )
        }

        section {
            h2 { +"Block Accounts" }
            p("muted") {
                +"Optional. Asked in order for articles the primary provider has lost. Pick ones on other "
                +"backbones, or one provider's servers in other regions."
            }
            hiddenInput(name = SettingsValidator.BLOCKS_MANAGED_MARKER) { value = FLAG_TRUE }
            p("muted") {
                id = "blocks-empty"
                if (blocks.isNotEmpty()) attributes["hidden"] = ""
                +"No block accounts configured."
            }
            div("card-list") {
                id = "block-list"
                blocks.forEachIndexed { index, row ->
                    blockCard(
                        displayPosition = index + 1,
                        row = row,
                        savedValues = savedValues,
                        validation = validation,
                    )
                }
            }
            TEMPLATE(
                initialAttributes = attributesMapOf(
                    key = "id",
                    value = "block-template",
                ),
                consumer = consumer,
            ).visit {
                blockCard(
                    displayPosition = 1,
                    row = BlockFormRow(
                        slot = 0,
                        sourceSlot = null,
                    ),
                    savedValues = emptyMap(),
                    validation = null,
                    isTemplate = true,
                )
            }
            div("add-row") {
                button(
                    classes = "button-accent",
                    type = ButtonType.button,
                ) {
                    id = "add-block"
                    +"+ Add Block Server"
                }
            }
        }
    }
}

private fun FlowContent.blockCard(
    displayPosition: Int,
    row: BlockFormRow,
    savedValues: Map<String, String>,
    validation: SettingsValidationResult?,
    isTemplate: Boolean = false,
) {
    val slot = if (isTemplate) 0 else row.slot
    val prefix = if (isTemplate) "" else blockPrefix(slot)
    val hasSavedPassword = !isTemplate && row.sourceSlot?.let { source ->
        savedValues[
            blockKey(
                slot = source,
                suffix = SUFFIX_PASS,
            ),
        ]
    }?.isNotBlank() == true
    val savedHost = row.sourceSlot?.takeUnless { isTemplate }?.let { source ->
        savedValues[
            blockKey(
                slot = source,
                suffix = SUFFIX_HOST,
            ),
        ]?.trim()
    }.orEmpty()
    val cardTitle = row.host.trim().ifEmpty { "Block Server #$displayPosition" }

    div("item-card") {
        attributes["data-block-card"] = ""
        attributes["data-saved-has-pass"] = if (hasSavedPassword) FLAG_TRUE else FLAG_FALSE
        attributes["data-saved-host"] = savedHost

        hiddenInput {
            attributes["data-part"] = SUFFIX_SOURCE_SLOT
            if (!isTemplate) name = "$prefix$SUFFIX_SOURCE_SLOT"
            value = row.sourceSlot?.toString().orEmpty()
        }

        cardHeader(
            displayPosition = displayPosition,
            cardTitle = cardTitle,
            removeAttribute = "data-remove-block",
        )

        div("fields") {
            cardTextField(
                prefix = prefix,
                part = SUFFIX_HOST,
                label = "Host",
                value = row.host,
                placeholder = "block.example.com",
                columns = 4,
                required = true,
                isTemplate = isTemplate,
                errors = if (isTemplate) emptyList() else validation?.errorsForField("$prefix$SUFFIX_HOST").orEmpty(),
            )
            cardTextField(
                prefix = prefix,
                part = SUFFIX_PORT,
                label = "Port",
                value = row.port,
                placeholder = DEFAULT_USENET_PORT.toString(),
                columns = 2,
                required = false,
                numeric = true,
                isTemplate = isTemplate,
                errors = if (isTemplate) emptyList() else validation?.errorsForField("$prefix$SUFFIX_PORT").orEmpty(),
            )
            cardTextField(
                prefix = prefix,
                part = SUFFIX_USER,
                label = "User",
                value = row.username,
                placeholder = "Optional",
                columns = 3,
                required = false,
                isTemplate = isTemplate,
                errors = if (isTemplate) emptyList() else validation?.errorsForField("$prefix$SUFFIX_USER").orEmpty(),
            )
            cardSecretField(
                prefix = prefix,
                part = SUFFIX_PASS,
                clearPart = PART_CLEAR_PASS,
                clearName = "$prefix$SUFFIX_PASS".clearKey(),
                label = "Password",
                hasSaved = hasSavedPassword,
                clearChecked = row.clearPassword,
                required = false,
                columns = 3,
                isTemplate = isTemplate,
                errors = if (isTemplate) emptyList() else validation?.errorsForField("$prefix$SUFFIX_PASS").orEmpty(),
            )
            cardTextField(
                prefix = prefix,
                part = SUFFIX_CONNECTIONS,
                label = "Connections",
                value = row.connections,
                placeholder = DEFAULT_BLOCK_CONNECTIONS.toString(),
                columns = 2,
                required = false,
                numeric = true,
                isTemplate = isTemplate,
                errors = if (isTemplate) {
                    emptyList()
                } else {
                    validation?.errorsForField("$prefix$SUFFIX_CONNECTIONS").orEmpty()
                },
            )
            cardCheckboxField(
                prefix = prefix,
                part = SUFFIX_TLS,
                label = "Use TLS",
                checked = row.tls,
                columns = 2,
                isTemplate = isTemplate,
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

        cardFooter(testAttributeName = "data-test-block")
    }
}
