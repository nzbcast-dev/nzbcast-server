package nzbcast.server.settings

import io.ktor.http.Parameters
import kotlinx.html.ButtonType
import kotlinx.html.HTML
import kotlinx.html.FormMethod
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.footer
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.id
import kotlinx.html.lang
import kotlinx.html.meta
import kotlinx.html.nav
import kotlinx.html.p
import kotlinx.html.script
import kotlinx.html.span
import kotlinx.html.style
import kotlinx.html.submitInput
import kotlinx.html.title
import kotlinx.html.unsafe
import nzbcast.shared.IndexerStatus

internal fun HTML.settingsPage(
    savedValues: Map<String, String>,
    submittedForm: Parameters?,
    indexers: List<IndexerFormRow>,
    blocks: List<BlockFormRow>,
    validation: SettingsValidationResult?,
    savedBanner: Boolean,
    indexerStatus: IndexerStatus?,
    missing: List<String>,
    hasPassword: Boolean,
    failedReleaseCount: Long = 0L,
    unavailableTitleCount: Long = 0L,
) {
    fun scalar(key: String): String =
        submittedForm?.get(key) ?: savedValues[key].orEmpty()

    fun isChecked(key: String): Boolean =
        submittedForm?.isChecked(key) == true

    val initialSection = validation?.firstErrorSection
    val activeSection = initialSection ?: SettingsSection.CATALOG

    lang = "en"
    head {
        meta(charset = "utf-8")
        meta(
            name = "viewport",
            content = "width=device-width, initial-scale=1",
        )
        title("NzbCast settings")
        style { unsafe { raw(SETTINGS_STYLE) } }
    }
    body {
        header {
            div("header-top") {
                h1 { +"NzbCast settings" }
                div("header-links") {
                    a(href = ROUTE_LOGS) { +"Logs" }
                    healthCheckButton("Health")
                }
            }
            p("muted") { +"Saving restarts the server. Apps reconnect by themselves a few seconds later." }
        }
        if (savedBanner) {
            p("saved") {
                attributes["role"] = "status"
                +"Saved. The server is restarting and will be back in a few seconds."
            }
        }
        if (validation != null && !validation.isValid) {
            div("error-banner") {
                id = "server-error-banner"
                attributes["role"] = "alert"
                +"Please fix the highlighted settings before saving."
            }
        }
        div("error-banner") {
            id = "client-error-banner"
            attributes["role"] = "alert"
            attributes["hidden"] = ""
            +"Please fix the highlighted settings before saving."
        }
        form(
            action = ROUTE_SETTINGS,
            method = FormMethod.post,
        ) {
            id = "settings-form"
            attributes["novalidate"] = ""
            if (initialSection != null) {
                attributes["data-initial-tab"] = initialSection.id
            }
            nav("tabs") {
                attributes["role"] = "tablist"
                attributes["aria-label"] = "Settings sections"
                for (section in SettingsSection.entries) {
                    val errorCount = validation?.errorCountForSection(section) ?: 0
                    val isActive = section == activeSection
                    button(
                        classes = if (isActive) "tab active" else "tab",
                        type = ButtonType.button,
                    ) {
                        attributes["role"] = "tab"
                        attributes["data-tab"] = section.id
                        attributes["aria-controls"] = "panel-${section.id}"
                        attributes["aria-selected"] = isActive.toString()
                        +section.label
                        span("tab-badge") {
                            attributes["data-tab-badge"] = section.id
                            if (errorCount == 0) attributes["hidden"] = ""
                            +errorCount.toString()
                        }
                    }
                }
            }
            div("sections") {
                catalogPanel(
                    savedValues = savedValues,
                    submittedForm = submittedForm,
                    scalar = ::scalar,
                    isChecked = ::isChecked,
                    validation = validation,
                    active = activeSection == SettingsSection.CATALOG,
                )
                indexersPanel(
                    savedValues = savedValues,
                    indexers = indexers,
                    validation = validation,
                    indexerStatus = indexerStatus,
                    active = activeSection == SettingsSection.INDEXERS,
                )
                usenetPanel(
                    savedValues = savedValues,
                    submittedForm = submittedForm,
                    scalar = ::scalar,
                    isChecked = ::isChecked,
                    blocks = blocks,
                    validation = validation,
                    active = activeSection == SettingsSection.USENET,
                )
                accessPanel(
                    savedValues = savedValues,
                    scalar = ::scalar,
                    validation = validation,
                    missing = missing,
                    hasPassword = hasPassword,
                    failedReleaseCount = failedReleaseCount,
                    unavailableTitleCount = unavailableTitleCount,
                    active = activeSection == SettingsSection.ACCESS,
                )
            }
            footer { submitInput { value = "Save and restart" } }
            script { unsafe { raw(SETTINGS_SCRIPT) } }
        }
    }
}
