package nzbcast.server.settings

import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.h2
import kotlinx.html.id
import kotlinx.html.label
import kotlinx.html.p
import kotlinx.html.passwordInput
import kotlinx.html.section
import kotlinx.html.span

internal fun FlowContent.accessPanel(
    savedValues: Map<String, String>,
    scalar: (String) -> String,
    validation: SettingsValidationResult?,
    missing: List<String>,
    hasPassword: Boolean,
    failedReleaseCount: Long,
    unavailableTitleCount: Long,
    active: Boolean,
) {
    val passwordSet = hasPassword || !savedValues[KEY_NZBCAST_PASSWORD].isNullOrBlank()
    val healthSummary = if (missing.isEmpty()) {
        "Configured (ready)"
    } else {
        "Unconfigured (missing: ${missing.joinToString(", ")})"
    }

    div(SettingsHtml.Css.TAB_PANEL) {
        id = SettingsHtml.Id.panel(SettingsSection.ACCESS)
        attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.TABPANEL
        attributes[SettingsHtml.Attr.DATA_TAB_PANEL] = SettingsSection.ACCESS.id
        if (!active) attributes[SettingsHtml.Attr.HIDDEN] = ""

        section {
            h2 { +"Access & Network" }
            p(SettingsHtml.Css.MUTED) { +"Asked for by this page, the logs, and apps signing in with any user name." }
            div(SettingsHtml.Css.FIELDS) {
                secretField(
                    name = KEY_NZBCAST_PASSWORD,
                    label = "New password",
                    hasSaved = passwordSet,
                    required = false,
                    hint = "Blank keeps the current one. Forgot it? Delete NZBCAST_PASSWORD from server.env " +
                        "and restart.",
                    columns = 3,
                    autocomplete = SettingsHtml.Attr.AUTOCOMPLETE_NEW_PASSWORD,
                    errors = validation?.errorsForField(KEY_NZBCAST_PASSWORD).orEmpty(),
                )
                div("${SettingsHtml.Css.FIELD_GROUP} ${SettingsHtml.Css.span(3)}") {
                    label {
                        htmlFor = KEY_NZBCAST_PASSWORD_CONFIRM
                        span(SettingsHtml.Css.LABEL) { +"Confirm new password" }
                    }
                    passwordInput(name = KEY_NZBCAST_PASSWORD_CONFIRM) {
                        id = KEY_NZBCAST_PASSWORD_CONFIRM
                        attributes[SettingsHtml.Attr.AUTOCOMPLETE] = SettingsHtml.Attr.AUTOCOMPLETE_NEW_PASSWORD
                        placeholder = "Repeat new password"
                    }
                    fieldErrorSpan(
                        fieldName = KEY_NZBCAST_PASSWORD_CONFIRM,
                        errors = validation?.errorsForField(KEY_NZBCAST_PASSWORD_CONFIRM).orEmpty(),
                    )
                }
                textField(
                    name = KEY_NZBCAST_HOSTNAMES,
                    label = "Additional hostnames",
                    value = scalar(KEY_NZBCAST_HOSTNAMES),
                    placeholder = "box.tail1234.ts.net, media.example.com",
                    hint = "Optional comma- or space-separated hostnames or IPs accepted besides localhost " +
                        "and LAN names.",
                    columns = 6,
                    errors = validation?.errorsForField(KEY_NZBCAST_HOSTNAMES).orEmpty(),
                )
            }
            div(SettingsHtml.Css.INFO_BOX) {
                span { +"Server status: $healthSummary" }
            }
        }

        section {
            h2 { +"Maintenance" }
            p(SettingsHtml.Css.MUTED) {
                +"Dead releases and unavailable titles expire automatically after 14 days. Clear them now to retry "
                +"newer posts immediately."
            }
            div(SettingsHtml.Css.INFO_BOX) {
                span {
                    id = SettingsHtml.Id.FAILED_COUNTS
                    +"${formatCount(failedReleaseCount, "failed release")}, "
                    +formatCount(unavailableTitleCount, "unavailable title")
                }
            }
            div(SettingsHtml.Css.TEST_ACTION) {
                button(
                    classes = SettingsHtml.Css.BUTTON_SECONDARY,
                    type = ButtonType.button,
                ) {
                    id = SettingsHtml.Id.RESET_FAILED
                    attributes[SettingsHtml.Attr.DATA_RESET_FAILED] = ROUTE_RESET_FAILED
                    +"Clear failed & unavailable"
                }
                span(SettingsHtml.Css.TEST_RESULT) {
                    id = SettingsHtml.Id.RESET_FAILED_STATUS
                    attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.STATUS
                    attributes[SettingsHtml.Attr.ARIA_LIVE] = SettingsHtml.Attr.ARIA_LIVE_POLITE
                }
            }
        }
    }
}

private fun formatCount(
    count: Long,
    singular: String,
): String = if (count == 1L) "1 $singular" else "$count ${singular}s"
