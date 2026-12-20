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

    div("tab-panel") {
        id = "panel-${SettingsSection.ACCESS.id}"
        attributes["role"] = "tabpanel"
        attributes["data-tab-panel"] = SettingsSection.ACCESS.id
        if (!active) attributes["hidden"] = ""

        section {
            h2 { +"Access & Network" }
            p("muted") { +"Asked for by this page, the logs, and apps signing in with any user name." }
            div("fields") {
                secretField(
                    name = KEY_NZBCAST_PASSWORD,
                    label = "New password",
                    hasSaved = passwordSet,
                    required = false,
                    hint = "Blank keeps the current one. Forgot it? Delete NZBCAST_PASSWORD from server.env " +
                        "and restart.",
                    columns = 3,
                    autocomplete = "new-password",
                    errors = validation?.errorsForField(KEY_NZBCAST_PASSWORD).orEmpty(),
                )
                div("field-group span3") {
                    label {
                        htmlFor = KEY_NZBCAST_PASSWORD_CONFIRM
                        span("label") { +"Confirm new password" }
                    }
                    passwordInput(name = KEY_NZBCAST_PASSWORD_CONFIRM) {
                        id = KEY_NZBCAST_PASSWORD_CONFIRM
                        attributes["autocomplete"] = "new-password"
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
            div("info-box") {
                span { +"Server status: $healthSummary" }
            }
        }

        section {
            h2 { +"Maintenance" }
            p("muted") {
                +"Dead releases and unavailable titles expire automatically after 14 days. Clear them now to retry "
                +"reposted releases immediately."
            }
            div("info-box") {
                span {
                    id = "failed-counts"
                    +"${formatCount(failedReleaseCount, "failed release")}, "
                    +formatCount(unavailableTitleCount, "unavailable title")
                }
            }
            div("test-action") {
                button(
                    classes = "button-secondary",
                    type = ButtonType.button,
                ) {
                    id = "reset-failed"
                    attributes["data-reset-failed"] = ROUTE_RESET_FAILED
                    +"Clear failed & unavailable"
                }
                span("test-result") {
                    id = "reset-failed-status"
                    attributes["role"] = "status"
                    attributes["aria-live"] = "polite"
                }
            }
        }
    }
}

private fun formatCount(
    count: Long,
    singular: String,
): String = if (count == 1L) "1 $singular" else "$count ${singular}s"
