package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.html.respondHtml
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.FormMethod
import kotlinx.html.HTML
import kotlinx.html.InputType
import kotlinx.html.TEMPLATE
import kotlinx.html.a
import kotlinx.html.attributesMapOf
import kotlinx.html.body
import kotlinx.html.button
import kotlinx.html.checkBoxInput
import kotlinx.html.div
import kotlinx.html.footer
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.lang
import kotlinx.html.meta
import kotlinx.html.nav
import kotlinx.html.option
import kotlinx.html.p
import kotlinx.html.passwordInput
import kotlinx.html.script
import kotlinx.html.section
import kotlinx.html.select
import kotlinx.html.span
import kotlinx.html.style
import kotlinx.html.submitInput
import kotlinx.html.textInput
import kotlinx.html.title
import kotlinx.html.unsafe
import kotlinx.html.visit
import nzbcast.server.Settings
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.UnavailableStore
import nzbcast.server.sources.MaxQuality
import nzbcast.server.isSameOrigin
import nzbcast.server.parseEnabled
import nzbcast.server.parseTls
import nzbcast.server.sources.NewznabClient
import nzbcast.shared.IndexerStatus
import org.koin.ktor.ext.getKoin
import org.koin.ktor.ext.inject
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds

private val INDEXER_CHECK_TIMEOUT = 10.seconds
private const val SECRET_SET_PLACEHOLDER = "Set. Leave blank to keep it."
private const val SECRET_UNSET_PLACEHOLDER = "Not set"
private const val ROUTE_SETTINGS = "/settings"
private const val ROUTE_SETTINGS_SAVED = "/settings?saved=1"
private const val ROUTE_RESET_FAILED = "/settings/reset-failed"
private const val ROUTE_LOGS = "/logs"
private const val ROUTE_HEALTH = "/health"
private const val QUERY_SAVED = "saved"
private const val FLAG_TRUE = "1"
private const val FLAG_FALSE = "0"
private const val TEST_KIND_TMDB = "tmdb"
private const val TEST_KIND_OMDB = "omdb"
private const val TEST_KIND_PRIMARY_USENET = "primary"
private const val PART_CLEAR_API_KEY = "$CLEAR_PREFIX$SUFFIX_API_KEY"
private const val PART_CLEAR_PASS = "$CLEAR_PREFIX$SUFFIX_PASS"

/**
 * A sectioned web form on the LAN for the server's keys and addresses. Saving validates inputs, rewrites server.env,
 * and calls [restart] so the new values take effect.
 */
fun Route.settingsRoutes(
    settings: Settings,
    restart: () -> Unit = ::restartSoon,
) {
    // Resolved on first request, so the server starts (and /health answers) before it is configured.
    val http by inject<HttpClient>()

    suspend fun failedReleaseCount(): Long = getKoin().getOrNull<FailedReleaseStore>()?.count() ?: 0L

    suspend fun unavailableTitleCount(): Long = getKoin().getOrNull<UnavailableStore>()?.count() ?: 0L

    get(ROUTE_SETTINGS) {
        val savedValues = readEnvironment(settings.environmentFile)
        val savedBanner = call.request.queryParameters[QUERY_SAVED] == FLAG_TRUE
        val status = if (savedBanner) null else http.indexerStatus(savedValues)
        val failedCount = failedReleaseCount()
        val unavailableCount = unavailableTitleCount()
        call.respondHtml {
            settingsPage(
                savedValues = savedValues,
                submittedForm = null,
                indexers = SettingsValidator.indexerRowsFromEnvironment(savedValues),
                blocks = SettingsValidator.blockRowsFromEnvironment(savedValues),
                validation = null,
                savedBanner = savedBanner,
                indexerStatus = status,
                missing = settings.missing,
                hasPassword = !settings.password.isNullOrBlank(),
                failedReleaseCount = failedCount,
                unavailableTitleCount = unavailableCount,
            )
        }
    }

    post(ROUTE_RESET_FAILED) {
        if (!call.isSameOrigin()) {
            return@post call.respond(
                status = HttpStatusCode.Forbidden,
                message = "Cross-site request refused",
            )
        }
        getKoin().getOrNull<FailedReleaseStore>()?.clearAll()
        getKoin().getOrNull<UnavailableStore>()?.clearAll()
        call.respond(
            ResetFailedResult(
                failedCount = failedReleaseCount(),
                unavailableCount = unavailableTitleCount(),
            ),
        )
    }

    post(ROUTE_SETTINGS) {
        if (!call.isSameOrigin()) {
            return@post call.respond(
                status = HttpStatusCode.Forbidden,
                message = "Cross-site request refused",
            )
        }
        val savedValues = readEnvironment(settings.environmentFile)
        val form = call.receiveParameters()
        val validation = SettingsValidator.validate(
            form = form,
            saved = savedValues,
        )
        if (!validation.isValid) {
            val failedCount = failedReleaseCount()
            val unavailableCount = unavailableTitleCount()
            return@post call.respondHtml(HttpStatusCode.BadRequest) {
                settingsPage(
                    savedValues = savedValues,
                    submittedForm = form,
                    indexers = validation.indexers,
                    blocks = validation.blocks,
                    validation = validation,
                    savedBanner = false,
                    indexerStatus = null,
                    missing = settings.missing,
                    hasPassword = !settings.password.isNullOrBlank(),
                    failedReleaseCount = failedCount,
                    unavailableTitleCount = unavailableCount,
                )
            }
        }

        val updated = SettingsValidator.applySettingsForm(
            form = form,
            saved = savedValues,
        )
        writeEnvironment(
            file = settings.environmentFile,
            values = updated,
            removed = savedValues.keys - updated.keys,
        )
        restart()
        call.respondRedirect(ROUTE_SETTINGS_SAVED)
    }
}

/**
 * server.env's [saved] values with the [form]'s changes. A blank key or password keeps the saved one, but only while
 * the address it was saved for stays the same: it is never sent to another server.
 */
internal fun changedSettings(
    form: Parameters,
    saved: Map<String, String>,
): Map<String, String> = SettingsValidator.changedSettings(
    form = form,
    saved = saved,
)

/** Whether the saved primary indexer answers with its key; null if disabled or until URL and key are set. */
private suspend fun HttpClient.indexerStatus(values: Map<String, String>): IndexerStatus? {
    val enabledKey = indexerKey(
        slot = 1,
        suffix = SUFFIX_ENABLED,
    )
    if (!values[enabledKey].parseEnabled()) return null
    val urlKey = indexerKey(
        slot = 1,
        suffix = SUFFIX_URL,
    )
    val apiKeyName = indexerKey(
        slot = 1,
        suffix = SUFFIX_API_KEY,
    )
    val url = values[urlKey]
    val apiKey = values[apiKeyName]
    if (url.isNullOrBlank() || apiKey.isNullOrBlank()) return null
    return withTimeoutOrNull(INDEXER_CHECK_TIMEOUT) {
        NewznabClient(
            http = this@indexerStatus,
            baseUrl = url.trim(),
            apiKey = apiKey.trim(),
        ).status()
    } ?: IndexerStatus.Failed("No answer in ${INDEXER_CHECK_TIMEOUT.inWholeSeconds} seconds")
}

/** Exits a moment after the response leaves; fallback when no in-process reload callback is wired. */
internal fun restartSoon() {
    CoroutineScope(Dispatchers.Default).launch {
        delay(1.seconds)
        exitProcess(0)
    }
}

private fun HTML.settingsPage(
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

private fun FlowContent.catalogPanel(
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

private fun FlowContent.indexersPanel(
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

private fun FlowContent.usenetPanel(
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

private fun FlowContent.accessPanel(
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

private fun FlowContent.cardHeader(
    displayPosition: Int,
    cardTitle: String,
    removeAttribute: String,
) {
    div("card-header") {
        div("card-title-wrap") {
            span("priority-badge") {
                attributes["data-priority"] = ""
                +"#$displayPosition"
            }
            span("card-title") {
                attributes["data-card-title"] = ""
                +cardTitle
            }
        }
        div("card-actions") {
            button(
                classes = "button-secondary",
                type = ButtonType.button,
            ) {
                attributes["data-move-up"] = ""
                +"Move Up"
            }
            button(
                classes = "button-secondary",
                type = ButtonType.button,
            ) {
                attributes["data-move-down"] = ""
                +"Move Down"
            }
            button(
                classes = "button-danger",
                type = ButtonType.button,
            ) {
                attributes[removeAttribute] = ""
                +"Remove"
            }
        }
    }
}

private fun FlowContent.cardFooter(
    testAttributeName: String,
    testAttributeValue: String = "",
    buttonId: String? = null,
    resultId: String? = null,
) {
    div("card-footer") {
        div("test-row") {
            button(
                classes = "button-secondary",
                type = ButtonType.button,
            ) {
                buttonId?.let { id = it }
                attributes[testAttributeName] = testAttributeValue
                +"Test Connection"
            }
            span("test-result") {
                resultId?.let { id = it }
                attributes["data-test-result"] = ""
                attributes["hidden"] = ""
            }
        }
    }
}

private fun FlowContent.inlineTestAction(
    buttonId: String,
    testKind: String,
    resultId: String,
) {
    button(
        classes = "button-secondary",
        type = ButtonType.button,
    ) {
        id = buttonId
        attributes["data-test"] = testKind
        +"Test"
    }
    span("test-result") {
        id = resultId
        attributes["hidden"] = ""
    }
}

private fun fieldGroupClasses(
    columns: Int,
    errors: List<String>,
): String = buildString {
    append("field-group span$columns")
    if (errors.isNotEmpty()) append(" field-invalid")
}

private fun FlowContent.textField(
    name: String,
    label: String,
    value: String,
    placeholder: String? = null,
    hint: String? = null,
    columns: Int = 6,
    required: Boolean = false,
    numeric: Boolean = false,
    errors: List<String> = emptyList(),
) {
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            htmlFor = name
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        textInput(name = name) {
            id = name
            this.value = value
            placeholder?.let { this.placeholder = it }
            if (numeric) attributes["inputmode"] = "numeric"
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = name,
            errors = errors,
        )
    }
}

private fun FlowContent.selectField(
    name: String,
    label: String,
    selectedValue: String,
    choices: List<Pair<String, String>>,
    columns: Int = 6,
    errors: List<String> = emptyList(),
) {
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            htmlFor = name
            span("label") { +label }
        }
        select {
            id = name
            this.name = name
            for ((choice, choiceLabel) in choices) {
                option {
                    value = choice
                    selected = choice == selectedValue
                    +choiceLabel
                }
            }
        }
        fieldErrorSpan(
            fieldName = name,
            errors = errors,
        )
    }
}

private fun FlowContent.secretField(
    name: String,
    label: String,
    hasSaved: Boolean,
    required: Boolean,
    hint: String? = null,
    columns: Int = 6,
    autocomplete: String = "off",
    errors: List<String> = emptyList(),
    clearName: String? = null,
    clearChecked: Boolean = false,
    testAction: (FlowContent.() -> Unit)? = null,
) {
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            htmlFor = name
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        passwordInput(name = name) {
            id = name
            attributes["autocomplete"] = autocomplete
            attributes["data-has-saved"] = if (hasSaved) FLAG_TRUE else FLAG_FALSE
            placeholder = if (hasSaved) SECRET_SET_PLACEHOLDER else SECRET_UNSET_PLACEHOLDER
        }
        if (clearName != null || testAction != null) {
            div("inline-actions") {
                if (clearName != null) {
                    label("clear-toggle") {
                        htmlFor = clearName
                        input(
                            type = InputType.checkBox,
                            name = clearName,
                        ) {
                            id = clearName
                            value = "true"
                            checked = clearChecked
                            attributes["data-clear-target"] = name
                        }
                        span { +"Clear saved value" }
                    }
                }
                testAction?.invoke(this)
            }
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = name,
            errors = errors,
        )
    }
}

private fun FlowContent.cardTextField(
    prefix: String,
    part: String,
    label: String,
    value: String,
    placeholder: String? = null,
    hint: String? = null,
    columns: Int = 6,
    required: Boolean = false,
    numeric: Boolean = false,
    isTemplate: Boolean = false,
    errors: List<String> = emptyList(),
) {
    val fieldName = "$prefix$part"
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            attributes["data-for-part"] = part
            if (!isTemplate) htmlFor = fieldName
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        textInput {
            attributes["data-part"] = part
            if (!isTemplate) {
                name = fieldName
                id = fieldName
            }
            this.value = value
            placeholder?.let { this.placeholder = it }
            if (numeric) attributes["inputmode"] = "numeric"
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = if (isTemplate) null else fieldName,
            part = part,
            errors = errors,
        )
    }
}

private fun FlowContent.cardSecretField(
    prefix: String,
    part: String,
    clearPart: String,
    clearName: String,
    label: String,
    hasSaved: Boolean,
    clearChecked: Boolean,
    required: Boolean,
    hint: String? = null,
    columns: Int = 6,
    isTemplate: Boolean = false,
    errors: List<String> = emptyList(),
) {
    val fieldName = "$prefix$part"
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            attributes["data-for-part"] = part
            if (!isTemplate) htmlFor = fieldName
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        passwordInput {
            attributes["data-part"] = part
            attributes["autocomplete"] = "off"
            if (!isTemplate) {
                name = fieldName
                id = fieldName
            }
            placeholder = if (hasSaved) SECRET_SET_PLACEHOLDER else SECRET_UNSET_PLACEHOLDER
        }
        if (hasSaved && !isTemplate) {
            div("inline-actions") {
                label("clear-toggle") {
                    attributes["data-for-part"] = clearPart
                    htmlFor = clearName
                    input(
                        type = InputType.checkBox,
                        name = clearName,
                    ) {
                        id = clearName
                        value = "true"
                        checked = clearChecked
                        attributes["data-part"] = clearPart
                        attributes["data-clear-target"] = fieldName
                    }
                    span { +"Clear saved value" }
                }
            }
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = if (isTemplate) null else fieldName,
            part = part,
            errors = errors,
        )
    }
}

private fun FlowContent.cardCheckboxField(
    prefix: String,
    part: String,
    label: String,
    checked: Boolean,
    columns: Int = 2,
    isTemplate: Boolean = false,
) {
    val fieldName = "$prefix$part"
    div("field-group span$columns checkbox-field") {
        hiddenInput {
            attributes["data-part"] = "${part}_HIDDEN"
            if (!isTemplate) name = fieldName
            value = "false"
        }
        label("checkbox-row") {
            attributes["data-for-part"] = part
            if (!isTemplate) htmlFor = fieldName
            checkBoxInput {
                attributes["data-part"] = part
                if (!isTemplate) {
                    name = fieldName
                    id = fieldName
                }
                value = "true"
                this.checked = checked
            }
            span { +label }
        }
    }
}

private fun FlowContent.fieldErrorSpan(
    fieldName: String?,
    errors: List<String>,
    part: String? = null,
    elementId: String? = null,
) {
    span("field-error") {
        elementId?.let { id = it }
        part?.let { attributes["data-error-part"] = it }
        fieldName?.let { attributes["data-error-for"] = it }
        if (errors.isEmpty()) attributes["hidden"] = ""
        +errors.joinToString(" ")
    }
}

private fun FlowContent.healthCheckButton(label: String) {
    button(
        classes = "health-check",
        type = ButtonType.button,
    ) {
        attributes["data-health-check"] = ROUTE_HEALTH
        attributes["aria-live"] = "polite"
        span("health-label") { +label }
        span("health-icon") {
            attributes["data-health-icon"] = ""
            attributes["aria-hidden"] = "true"
        }
    }
}

private fun FlowContent.indexerStatus(status: IndexerStatus) {
    when (status) {
        is IndexerStatus.Working -> p("status working") { +"Connected to ${status.name}. The key works." }
        is IndexerStatus.Failed -> p("status failed") { +"Indexer check failed: ${status.reason}" }
    }
}
