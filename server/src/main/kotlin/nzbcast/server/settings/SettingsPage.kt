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

    lang = SettingsHtml.Doc.LANG_EN
    head {
        meta(charset = SettingsHtml.Doc.CHARSET_UTF8)
        meta(
            name = SettingsHtml.Doc.META_VIEWPORT,
            content = SettingsHtml.Doc.VIEWPORT_CONTENT,
        )
        title("NzbCast settings")
        style { unsafe { raw(SETTINGS_STYLE) } }
    }
    body {
        header {
            div(SettingsHtml.Css.HEADER_TOP) {
                h1 { +"NzbCast settings" }
                div(SettingsHtml.Css.HEADER_LINKS) {
                    a(href = ROUTE_LOGS) { +"Logs" }
                    healthCheckButton("Health")
                }
            }
            p(SettingsHtml.Css.MUTED) {
                +"Saving restarts the server. Apps reconnect by themselves a few seconds later."
            }
        }
        if (savedBanner) {
            p(SettingsHtml.Css.SAVED) {
                attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.STATUS
                +"Saved. The server is restarting and will be back in a few seconds."
            }
        }
        if (validation != null && !validation.isValid) {
            div(SettingsHtml.Css.ERROR_BANNER) {
                id = SettingsHtml.Id.SERVER_ERROR_BANNER
                attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.ALERT
                +"Please fix the highlighted settings before saving."
            }
        }
        div(SettingsHtml.Css.ERROR_BANNER) {
            id = SettingsHtml.Id.CLIENT_ERROR_BANNER
            attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.ALERT
            attributes[SettingsHtml.Attr.HIDDEN] = ""
            +"Please fix the highlighted settings before saving."
        }
        form(
            action = ROUTE_SETTINGS,
            method = FormMethod.post,
        ) {
            id = SettingsHtml.Id.SETTINGS_FORM
            attributes[SettingsHtml.Attr.NOVALIDATE] = ""
            if (initialSection != null) {
                attributes[SettingsHtml.Attr.DATA_INITIAL_TAB] = initialSection.id
            }
            nav(SettingsHtml.Css.TABS) {
                attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.TABLIST
                attributes[SettingsHtml.Attr.ARIA_LABEL] = "Settings sections"
                for (section in SettingsSection.entries) {
                    val errorCount = validation?.errorCountForSection(section) ?: 0
                    val isActive = section == activeSection
                    button(
                        classes = if (isActive) SettingsHtml.Css.TAB_ACTIVE else SettingsHtml.Css.TAB,
                        type = ButtonType.button,
                    ) {
                        attributes[SettingsHtml.Attr.ROLE] = SettingsHtml.Role.TAB
                        attributes[SettingsHtml.Attr.DATA_TAB] = section.id
                        attributes[SettingsHtml.Attr.ARIA_CONTROLS] = SettingsHtml.Id.panel(section)
                        attributes[SettingsHtml.Attr.ARIA_SELECTED] = isActive.toString()
                        +section.label
                        span(SettingsHtml.Css.TAB_BADGE) {
                            attributes[SettingsHtml.Attr.DATA_TAB_BADGE] = section.id
                            if (errorCount == 0) attributes[SettingsHtml.Attr.HIDDEN] = ""
                            +errorCount.toString()
                        }
                    }
                }
            }
            div(SettingsHtml.Css.SECTIONS) {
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
