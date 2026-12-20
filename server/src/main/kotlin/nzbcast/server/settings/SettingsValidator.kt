package nzbcast.server.settings

import io.ktor.http.Parameters
import nzbcast.server.blockNumbers
import nzbcast.server.indexerNumbers
import nzbcast.server.parseEnabled
import nzbcast.server.parseTls
import nzbcast.server.sources.Language
import nzbcast.server.sources.MaxQuality
import java.net.URI

/** Validates submitted settings forms and maps them cleanly onto server.env key/value pairs. */
internal object SettingsValidator {
    const val INDEXERS_MANAGED_MARKER = "INDEXERS_MANAGED"
    const val BLOCKS_MANAGED_MARKER = "BLOCKS_MANAGED"

    fun validate(
        form: Parameters,
        saved: Map<String, String>,
    ): SettingsValidationResult {
        val errors = mutableListOf<FieldError>()
        val indexers = parseIndexerRows(form)
        val blocks = parseBlockRows(form)

        validateCatalogAndLanguages(
            form = form,
            saved = saved,
            errors = errors,
        )
        validateIndexers(
            rows = indexers,
            saved = saved,
            errors = errors,
        )
        validatePrimaryUsenet(
            form = form,
            errors = errors,
        )
        blocks.forEach { row ->
            validateBlockRow(
                row = row,
                errors = errors,
            )
        }
        validateAccess(
            form = form,
            errors = errors,
        )

        return SettingsValidationResult(
            errors = errors,
            indexers = indexers,
            blocks = blocks,
        )
    }

    /**
     * Applies [form] onto [saved] for server.env persistence.
     *
     * Supports both full UI submissions (carrying [INDEXERS_MANAGED_MARKER] / [BLOCKS_MANAGED_MARKER], which
     * compact and remove deleted rows) and partial test/legacy submissions that omit unmanaged sections.
     */
    fun applySettingsForm(
        form: Parameters,
        saved: Map<String, String>,
    ): Map<String, String> {
        val values = saved.toMutableMap()
        applyScalarSettings(
            form = form,
            saved = saved,
            values = values,
        )
        applyIndexers(
            form = form,
            saved = saved,
            values = values,
        )
        applyBlocks(
            form = form,
            saved = saved,
            values = values,
        )
        return values
    }

    fun changedSettings(
        form: Parameters,
        saved: Map<String, String>,
    ): Map<String, String> = applySettingsForm(
        form = form,
        saved = saved,
    )

    fun indexerRowsFromEnvironment(values: Map<String, String>): List<IndexerFormRow> =
        (listOf(1) + indexerNumbers(values)).map { slot ->
            indexerRowFromEnvironment(
                slot = slot,
                values = values,
            )
        }

    fun blockRowsFromEnvironment(values: Map<String, String>): List<BlockFormRow> =
        blockNumbers(values).map { number ->
            val prefix = blockPrefix(number)
            val port = values["${prefix}$SUFFIX_PORT"].orEmpty()
            val resolvedPort = port.trim().toIntOrNull() ?: DEFAULT_USENET_PORT
            BlockFormRow(
                slot = number,
                sourceSlot = number,
                host = values["${prefix}$SUFFIX_HOST"].orEmpty(),
                port = port,
                tls = values["${prefix}$SUFFIX_TLS"].parseTls(port = resolvedPort),
                username = values["${prefix}$SUFFIX_USER"].orEmpty(),
                connections = values["${prefix}$SUFFIX_CONNECTIONS"].orEmpty(),
                enabled = values["${prefix}$SUFFIX_ENABLED"].parseEnabled(),
            )
        }

    private fun indexerRowFromEnvironment(
        slot: Int,
        values: Map<String, String>,
    ): IndexerFormRow {
        val nameKey = indexerKey(
            slot = slot,
            suffix = SUFFIX_NAME,
        )
        val urlKey = indexerKey(
            slot = slot,
            suffix = SUFFIX_URL,
        )
        val enabledKey = indexerKey(
            slot = slot,
            suffix = SUFFIX_ENABLED,
        )
        val timeoutKey = indexerKey(
            slot = slot,
            suffix = SUFFIX_TIMEOUT,
        )
        return IndexerFormRow(
            slot = slot,
            sourceSlot = slot,
            name = values[nameKey].orEmpty(),
            url = values[urlKey].orEmpty(),
            enabled = values[enabledKey].parseEnabled(),
            timeout = values[timeoutKey].orEmpty(),
        )
    }

    fun parseIndexerRows(form: Parameters): List<IndexerFormRow> {
        val slots = discoverIndexerSlots(form)
        return slots.map { slot ->
            val prefix = indexerPrefix(slot)
            val sourceSlotParameter = "${prefix}$SUFFIX_SOURCE_SLOT"
            val sourceSlot = if (sourceSlotParameter in form.names()) {
                form[sourceSlotParameter]?.trim()?.toIntOrNull()
            } else {
                slot
            }
            IndexerFormRow(
                slot = slot,
                sourceSlot = sourceSlot,
                name = form["${prefix}$SUFFIX_NAME"].orEmpty(),
                url = form["${prefix}$SUFFIX_URL"].orEmpty(),
                apiKey = form["${prefix}$SUFFIX_API_KEY"].orEmpty(),
                clearApiKey = form.isChecked("${prefix}$SUFFIX_API_KEY".clearKey()),
                enabled = form.booleanOrNull("${prefix}$SUFFIX_ENABLED") ?: true,
                timeout = form["${prefix}$SUFFIX_TIMEOUT"].orEmpty(),
            )
        }
    }

    fun parseBlockRows(form: Parameters): List<BlockFormRow> {
        val slots = discoverBlockSlots(form)
        return slots.map { slot ->
            val prefix = blockPrefix(slot)
            val sourceSlotParameter = "${prefix}$SUFFIX_SOURCE_SLOT"
            val sourceSlot = if (sourceSlotParameter in form.names()) {
                form[sourceSlotParameter]?.trim()?.toIntOrNull()
            } else {
                slot
            }
            val port = form["${prefix}$SUFFIX_PORT"].orEmpty()
            val resolvedPort = port.trim().toIntOrNull() ?: DEFAULT_USENET_PORT
            val tls = form.booleanOrNull("${prefix}$SUFFIX_TLS") ?: (resolvedPort != PLAIN_NNTP_PORT)
            BlockFormRow(
                slot = slot,
                sourceSlot = sourceSlot,
                host = form["${prefix}$SUFFIX_HOST"].orEmpty(),
                port = port,
                tls = tls,
                username = form["${prefix}$SUFFIX_USER"].orEmpty(),
                password = form["${prefix}$SUFFIX_PASS"].orEmpty(),
                clearPassword = form.isChecked("${prefix}$SUFFIX_PASS".clearKey()),
                connections = form["${prefix}$SUFFIX_CONNECTIONS"].orEmpty(),
                enabled = form.booleanOrNull("${prefix}$SUFFIX_ENABLED") ?: true,
            )
        }
    }

    private fun applyScalarSettings(
        form: Parameters,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        // Secrets without a target address: blank keeps existing, non-blank replaces, CLEAR_ removes.
        form[KEY_TMDB_READ_TOKEN]?.clean()?.takeIf { it.isNotEmpty() }?.let { values[KEY_TMDB_READ_TOKEN] = it }
        if (form.isChecked(KEY_OMDB_API_KEY.clearKey())) {
            values -= KEY_OMDB_API_KEY
        } else {
            form[KEY_OMDB_API_KEY]?.clean()?.takeIf { it.isNotEmpty() }?.let { values[KEY_OMDB_API_KEY] = it }
        }
        form[KEY_NZBCAST_PASSWORD]?.clean()?.takeIf { it.isNotEmpty() }?.let { values[KEY_NZBCAST_PASSWORD] = it }

        // Plain scalar fields: present values overwrite (or remove when cleared to blank for optional keys).
        for (name in PLAIN_SCALAR_KEYS) {
            val rawValue = form[name] ?: continue
            val cleaned = rawValue.clean()
            if (name in OPTIONAL_REMOVABLE_KEYS) {
                values.putOrRemove(
                    key = name,
                    value = cleaned,
                )
            } else {
                values[name] = cleaned
            }
        }
        form.booleanOrNull(KEY_USENET_TLS)?.let { values[KEY_USENET_TLS] = it.toString() }
        form.booleanOrNull(KEY_NZBCAST_PREWARM_NEXT_EPISODE)
            ?.let { values[KEY_NZBCAST_PREWARM_NEXT_EPISODE] = it.toString() }

        // Primary Usenet password with anti-exfiltration and explicit clear support.
        val submittedHost = form[KEY_USENET_HOST]?.clean() ?: saved[KEY_USENET_HOST]?.trim().orEmpty()
        val savedHost = saved[KEY_USENET_HOST]?.trim().orEmpty()
        val typedPassword = form[KEY_USENET_PASS]?.clean().orEmpty()
        when {
            form.isChecked(KEY_USENET_PASS.clearKey()) -> values -= KEY_USENET_PASS
            typedPassword.isNotEmpty() -> values[KEY_USENET_PASS] = typedPassword
            submittedHost != savedHost -> values -= KEY_USENET_PASS
        }
    }

    private fun applyIndexers(
        form: Parameters,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        val rows = parseIndexerRows(form)
        if (INDEXERS_MANAGED_MARKER in form.names()) {
            values.keys.removeAll { INDEXER_KEY_PATTERN.matches(it) }
            rows.forEachIndexed { index, row ->
                writeIndexerRow(
                    targetSlot = index + 1,
                    row = row,
                    saved = saved,
                    values = values,
                )
            }
            return
        }

        // Partial-form compatibility: update only indexer slots mentioned in the form.
        for (row in rows) {
            applyPartialIndexerRow(
                row = row,
                form = form,
                saved = saved,
                values = values,
            )
        }
    }

    private fun applyPartialIndexerRow(
        row: IndexerFormRow,
        form: Parameters,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        val prefix = indexerPrefix(row.slot)
        if ("${prefix}$SUFFIX_URL" in form.names()) {
            values["${prefix}$SUFFIX_URL"] = row.url.clean()
        }
        if ("${prefix}$SUFFIX_NAME" in form.names()) {
            values.putOrRemove(
                key = "${prefix}$SUFFIX_NAME",
                value = row.name.clean(),
            )
        }
        if ("${prefix}$SUFFIX_TIMEOUT" in form.names()) {
            values.putOrRemove(
                key = "${prefix}$SUFFIX_TIMEOUT",
                value = row.timeout.clean(),
            )
        }
        form.booleanOrNull("${prefix}$SUFFIX_ENABLED")?.let { values["${prefix}$SUFFIX_ENABLED"] = it.toString() }

        val apiKeyName = "${prefix}$SUFFIX_API_KEY"
        val typedKey = row.apiKey.clean()
        when {
            row.clearApiKey -> values -= apiKeyName
            typedKey.isNotEmpty() -> values[apiKeyName] = typedKey
            else -> {
                val retained = retainedIndexerKeyForSlot(
                    row = row,
                    submittedUrl = values["${prefix}$SUFFIX_URL"]?.trim().orEmpty(),
                    saved = saved,
                )
                if (retained != null) {
                    values[apiKeyName] = retained
                } else {
                    values -= apiKeyName
                }
            }
        }
    }

    private fun writeIndexerRow(
        targetSlot: Int,
        row: IndexerFormRow,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        val prefix = indexerPrefix(targetSlot)
        val url = row.url.clean()
        values["${prefix}$SUFFIX_URL"] = url

        val name = row.name.clean()
        if (name.isNotEmpty()) values["${prefix}$SUFFIX_NAME"] = name
        val timeout = row.timeout.clean()
        if (timeout.isNotEmpty()) values["${prefix}$SUFFIX_TIMEOUT"] = timeout
        values["${prefix}$SUFFIX_ENABLED"] = row.enabled.toString()

        val typedKey = row.apiKey.clean()
        val apiKey = when {
            row.clearApiKey -> null
            typedKey.isNotEmpty() -> typedKey
            else -> retainedIndexerKeyForSlot(
                row = row,
                submittedUrl = url,
                saved = saved,
            )
        }
        if (apiKey != null) values["${prefix}$SUFFIX_API_KEY"] = apiKey
    }

    private fun applyBlocks(
        form: Parameters,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        val rows = parseBlockRows(form)
        if (BLOCKS_MANAGED_MARKER in form.names()) {
            values.keys.removeAll { BLOCK_KEY_PATTERN.matches(it) }
            rows.forEachIndexed { index, row ->
                writeBlockRow(
                    targetSlot = index + 1,
                    row = row,
                    saved = saved,
                    values = values,
                )
            }
            return
        }

        // Partial-form compatibility: preserve omitted block slots, drop slots with blank HOST, keep secrets safe.
        for (row in rows) {
            applyPartialBlockRow(
                row = row,
                form = form,
                saved = saved,
                values = values,
            )
        }
    }

    private fun applyPartialBlockRow(
        row: BlockFormRow,
        form: Parameters,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        val prefix = blockPrefix(row.slot)
        val hostInForm = "${prefix}$SUFFIX_HOST" in form.names()
        val submittedHost = if (hostInForm) row.host.clean() else saved["${prefix}$SUFFIX_HOST"]?.trim().orEmpty()
        if (hostInForm && submittedHost.isEmpty()) {
            values.keys.removeAll { key -> key.startsWith(prefix) }
            return
        }
        if (hostInForm) values["${prefix}$SUFFIX_HOST"] = submittedHost
        if ("${prefix}$SUFFIX_PORT" in form.names()) {
            values.putOrRemove(
                key = "${prefix}$SUFFIX_PORT",
                value = row.port.clean(),
            )
        }
        form.booleanOrNull("${prefix}$SUFFIX_TLS")?.let { values["${prefix}$SUFFIX_TLS"] = it.toString() }
        if ("${prefix}$SUFFIX_USER" in form.names()) {
            values.putOrRemove(
                key = "${prefix}$SUFFIX_USER",
                value = row.username.clean(),
            )
        }
        if ("${prefix}$SUFFIX_CONNECTIONS" in form.names()) {
            values.putOrRemove(
                key = "${prefix}$SUFFIX_CONNECTIONS",
                value = row.connections.clean(),
            )
        }
        form.booleanOrNull("${prefix}$SUFFIX_ENABLED")?.let { values["${prefix}$SUFFIX_ENABLED"] = it.toString() }

        val passwordKey = "${prefix}$SUFFIX_PASS"
        val typedPassword = row.password.clean()
        when {
            row.clearPassword -> values -= passwordKey
            typedPassword.isNotEmpty() -> values[passwordKey] = typedPassword
            else -> {
                val retained = retainedBlockPasswordForSlot(
                    row = row,
                    submittedHost = submittedHost,
                    saved = saved,
                )
                if (retained != null) {
                    values[passwordKey] = retained
                } else {
                    values -= passwordKey
                }
            }
        }
    }

    private fun writeBlockRow(
        targetSlot: Int,
        row: BlockFormRow,
        saved: Map<String, String>,
        values: MutableMap<String, String>,
    ) {
        val prefix = blockPrefix(targetSlot)
        val host = row.host.clean()
        values["${prefix}$SUFFIX_HOST"] = host
        row.port.clean().takeIf { it.isNotEmpty() }?.let { values["${prefix}$SUFFIX_PORT"] = it }
        values["${prefix}$SUFFIX_TLS"] = row.tls.toString()
        row.username.clean().takeIf { it.isNotEmpty() }?.let { values["${prefix}$SUFFIX_USER"] = it }
        row.connections.clean().takeIf { it.isNotEmpty() }?.let { values["${prefix}$SUFFIX_CONNECTIONS"] = it }
        values["${prefix}$SUFFIX_ENABLED"] = row.enabled.toString()

        val typedPassword = row.password.clean()
        val password = when {
            row.clearPassword -> null
            typedPassword.isNotEmpty() -> typedPassword
            else -> retainedBlockPasswordForSlot(
                row = row,
                submittedHost = host,
                saved = saved,
            )
        }
        if (password != null) values["${prefix}$SUFFIX_PASS"] = password
    }

    private fun validateCatalogAndLanguages(
        form: Parameters,
        saved: Map<String, String>,
        errors: MutableList<FieldError>,
    ) {
        validateTmdbToken(
            rawToken = form[KEY_TMDB_READ_TOKEN],
            saved = saved,
            errors = errors,
        )
        if (form[KEY_OMDB_API_KEY].hasLineBreak()) {
            errors += FieldError(
                field = KEY_OMDB_API_KEY,
                section = SettingsSection.CATALOG,
                message = "OMDb API key must not contain line breaks.",
            )
        }
        validateLanguageField(
            rawValue = form[KEY_NZBCAST_LANGUAGE],
            field = KEY_NZBCAST_LANGUAGE,
            label = "Audio language",
            errorMessage = "Select a valid audio language.",
            errors = errors,
        )
        validateLanguageField(
            rawValue = form[KEY_NZBCAST_SUBTITLE_LANGUAGE],
            field = KEY_NZBCAST_SUBTITLE_LANGUAGE,
            label = "Subtitle language",
            errorMessage = "Select a valid subtitle language.",
            errors = errors,
        )
        validateSubtitleMode(
            rawMode = form[KEY_NZBCAST_SUBTITLES],
            errors = errors,
        )
        validateMaxQuality(
            rawQuality = form[KEY_NZBCAST_MAX_QUALITY],
            errors = errors,
        )
    }

    private fun validateTmdbToken(
        rawToken: String?,
        saved: Map<String, String>,
        errors: MutableList<FieldError>,
    ) {
        if (rawToken.hasLineBreak()) {
            errors += FieldError(
                field = KEY_TMDB_READ_TOKEN,
                section = SettingsSection.CATALOG,
                message = "TMDB token must not contain line breaks.",
            )
            return
        }
        if (rawToken.isNullOrBlank() && saved[KEY_TMDB_READ_TOKEN].isNullOrBlank()) {
            errors += FieldError(
                field = KEY_TMDB_READ_TOKEN,
                section = SettingsSection.CATALOG,
                message = "TMDB read access token is required.",
            )
        }
    }

    private fun validateLanguageField(
        rawValue: String?,
        field: String,
        label: String,
        errorMessage: String,
        errors: MutableList<FieldError>,
    ) {
        if (rawValue.hasLineBreak()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.CATALOG,
                message = "$label must not contain line breaks.",
            )
            return
        }
        val code = rawValue?.trim().orEmpty()
        if (code.isNotEmpty() && Language.entries.none { it.code == code }) {
            errors += FieldError(
                field = field,
                section = SettingsSection.CATALOG,
                message = errorMessage,
            )
        }
    }

    private fun validateSubtitleMode(
        rawMode: String?,
        errors: MutableList<FieldError>,
    ) {
        if (rawMode.hasLineBreak()) {
            errors += FieldError(
                field = KEY_NZBCAST_SUBTITLES,
                section = SettingsSection.CATALOG,
                message = "Subtitle mode must not contain line breaks.",
            )
            return
        }
        val trimmed = rawMode?.trim().orEmpty()
        if (trimmed.isNotEmpty() && trimmed != ALWAYS_SUBTITLE_MODE) {
            errors += FieldError(
                field = KEY_NZBCAST_SUBTITLES,
                section = SettingsSection.CATALOG,
                message = "Select a valid subtitle mode.",
            )
        }
    }

    private fun validateMaxQuality(
        rawQuality: String?,
        errors: MutableList<FieldError>,
    ) {
        if (rawQuality.hasLineBreak()) {
            errors += FieldError(
                field = KEY_NZBCAST_MAX_QUALITY,
                section = SettingsSection.CATALOG,
                message = "Max video quality must not contain line breaks.",
            )
            return
        }
        val trimmed = rawQuality?.trim()?.lowercase().orEmpty()
        if (trimmed.isNotEmpty() && MaxQuality.entries.none { it.code == trimmed }) {
            errors += FieldError(
                field = KEY_NZBCAST_MAX_QUALITY,
                section = SettingsSection.CATALOG,
                message = "Select a valid max video quality.",
            )
        }
    }

    private fun validateIndexers(
        rows: List<IndexerFormRow>,
        saved: Map<String, String>,
        errors: MutableList<FieldError>,
    ) {
        if (rows.isEmpty()) {
            errors += FieldError(
                field = INDEXERS_ERROR_FIELD,
                section = SettingsSection.INDEXERS,
                message = "At least one indexer is required.",
            )
            return
        }
        if (rows.none { it.enabled }) {
            errors += FieldError(
                field = INDEXERS_ERROR_FIELD,
                section = SettingsSection.INDEXERS,
                message = "At least one indexer must be enabled.",
            )
        }
        for (row in rows) {
            validateIndexerRow(
                row = row,
                saved = saved,
                errors = errors,
            )
        }
    }

    private fun validateIndexerRow(
        row: IndexerFormRow,
        saved: Map<String, String>,
        errors: MutableList<FieldError>,
    ) {
        val prefix = indexerPrefix(row.slot)
        if (row.name.hasLineBreak()) {
            errors += FieldError(
                field = "${prefix}$SUFFIX_NAME",
                section = SettingsSection.INDEXERS,
                message = "Indexer name must not contain line breaks.",
            )
        }
        validateIndexerUrl(
            row = row,
            prefix = prefix,
            errors = errors,
        )
        validateIndexerApiKey(
            row = row,
            prefix = prefix,
            saved = saved,
            errors = errors,
        )
        validateIntRange(
            rawValue = row.timeout,
            field = "${prefix}$SUFFIX_TIMEOUT",
            section = SettingsSection.INDEXERS,
            label = "Timeout",
            range = MIN_INDEXER_TIMEOUT_SECONDS..MAX_INDEXER_TIMEOUT_SECONDS,
            errors = errors,
            invalidRangeMessage =
                "Timeout must be between $MIN_INDEXER_TIMEOUT_SECONDS and $MAX_INDEXER_TIMEOUT_SECONDS seconds.",
        )
    }

    private fun validateIndexerUrl(
        row: IndexerFormRow,
        prefix: String,
        errors: MutableList<FieldError>,
    ) {
        val field = "${prefix}$SUFFIX_URL"
        if (row.url.hasLineBreak()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.INDEXERS,
                message = "Indexer URL must not contain line breaks.",
            )
            return
        }
        val trimmedUrl = row.url.trim()
        if (trimmedUrl.isEmpty()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.INDEXERS,
                message = "Indexer URL is required.",
            )
            return
        }
        if (!trimmedUrl.isValidHttpUrl()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.INDEXERS,
                message = "Enter a valid http:// or https:// URL.",
            )
        }
    }

    private fun validateIndexerApiKey(
        row: IndexerFormRow,
        prefix: String,
        saved: Map<String, String>,
        errors: MutableList<FieldError>,
    ) {
        val field = "${prefix}$SUFFIX_API_KEY"
        if (row.apiKey.hasLineBreak()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.INDEXERS,
                message = "API key must not contain line breaks.",
            )
            return
        }
        val trimmedUrl = row.url.trim()
        val hasTypedKey = !row.clearApiKey && row.apiKey.trim().isNotEmpty()
        val hasRetainedKey = !row.clearApiKey &&
            row.apiKey.trim().isEmpty() &&
            retainedIndexerKeyForSlot(
                row = row,
                submittedUrl = trimmedUrl,
                saved = saved,
            ) != null
        if (hasTypedKey || hasRetainedKey) return

        val savedKey = row.sourceSlot?.let { slot ->
            saved[indexerKey(
                slot = slot,
                suffix = SUFFIX_API_KEY,
            )]
        }
        val savedUrl = row.sourceSlot?.let { slot ->
            saved[indexerKey(
                slot = slot,
                suffix = SUFFIX_URL,
            )]?.trim()
        }
        val urlChanged = !savedKey.isNullOrBlank() && savedUrl != trimmedUrl
        val message = if (urlChanged) {
            "Enter an API key for the new indexer URL."
        } else {
            "Indexer API key is required."
        }
        errors += FieldError(
            field = field,
            section = SettingsSection.INDEXERS,
            message = message,
        )
    }

    private fun validatePrimaryUsenet(
        form: Parameters,
        errors: MutableList<FieldError>,
    ) {
        validateUsenetHost(
            rawHost = form[KEY_USENET_HOST],
            field = KEY_USENET_HOST,
            requiredMessage = "Usenet host is required.",
            errors = errors,
        )
        validateIntRange(
            rawValue = form[KEY_USENET_PORT],
            field = KEY_USENET_PORT,
            section = SettingsSection.USENET,
            label = "Port",
            range = MIN_PORT..MAX_PORT,
            errors = errors,
        )
        if (form[KEY_USENET_USER].hasLineBreak()) {
            errors += FieldError(
                field = KEY_USENET_USER,
                section = SettingsSection.USENET,
                message = "Username must not contain line breaks.",
            )
        }
        if (form[KEY_USENET_PASS].hasLineBreak()) {
            errors += FieldError(
                field = KEY_USENET_PASS,
                section = SettingsSection.USENET,
                message = "Password must not contain line breaks.",
            )
        }
        validateIntRange(
            rawValue = form[KEY_USENET_CONNECTIONS],
            field = KEY_USENET_CONNECTIONS,
            section = SettingsSection.USENET,
            label = "Connections",
            range = MIN_CONNECTIONS..MAX_CONNECTIONS,
            errors = errors,
        )
    }

    private fun validateBlockRow(
        row: BlockFormRow,
        errors: MutableList<FieldError>,
    ) {
        val prefix = blockPrefix(row.slot)
        validateUsenetHost(
            rawHost = row.host,
            field = "${prefix}$SUFFIX_HOST",
            requiredMessage = "Block server host is required.",
            errors = errors,
        )
        validateIntRange(
            rawValue = row.port,
            field = "${prefix}$SUFFIX_PORT",
            section = SettingsSection.USENET,
            label = "Port",
            range = MIN_PORT..MAX_PORT,
            errors = errors,
        )
        if (row.username.hasLineBreak()) {
            errors += FieldError(
                field = "${prefix}$SUFFIX_USER",
                section = SettingsSection.USENET,
                message = "Username must not contain line breaks.",
            )
        }
        if (row.password.hasLineBreak()) {
            errors += FieldError(
                field = "${prefix}$SUFFIX_PASS",
                section = SettingsSection.USENET,
                message = "Password must not contain line breaks.",
            )
        }
        validateIntRange(
            rawValue = row.connections,
            field = "${prefix}$SUFFIX_CONNECTIONS",
            section = SettingsSection.USENET,
            label = "Connections",
            range = MIN_CONNECTIONS..MAX_CONNECTIONS,
            errors = errors,
        )
    }

    private fun validateUsenetHost(
        rawHost: String?,
        field: String,
        requiredMessage: String,
        errors: MutableList<FieldError>,
    ) {
        if (rawHost.hasLineBreak() || rawHost.hasControlCharacters()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.USENET,
                message = "Host must not contain control characters.",
            )
            return
        }
        if (rawHost.isNullOrBlank()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.USENET,
                message = requiredMessage,
            )
            return
        }
        if (!rawHost.trim().isValidHostOrIp()) {
            errors += FieldError(
                field = field,
                section = SettingsSection.USENET,
                message = "Enter a valid hostname or IP without a port or scheme.",
            )
        }
    }

    private fun validateAccess(
        form: Parameters,
        errors: MutableList<FieldError>,
    ) {
        val rawPassword = form[KEY_NZBCAST_PASSWORD]
        val rawConfirm = form[KEY_NZBCAST_PASSWORD_CONFIRM]
        if (rawPassword.hasLineBreak()) {
            errors += FieldError(
                field = KEY_NZBCAST_PASSWORD,
                section = SettingsSection.ACCESS,
                message = "Password must not contain line breaks.",
            )
        }
        if (rawConfirm.hasLineBreak()) {
            errors += FieldError(
                field = KEY_NZBCAST_PASSWORD_CONFIRM,
                section = SettingsSection.ACCESS,
                message = "Password confirmation must not contain line breaks.",
            )
        }
        if (KEY_NZBCAST_PASSWORD_CONFIRM in form.names()) {
            val password = rawPassword?.trim().orEmpty()
            val confirm = rawConfirm?.trim().orEmpty()
            if ((password.isNotEmpty() || confirm.isNotEmpty()) && password != confirm) {
                errors += FieldError(
                    field = KEY_NZBCAST_PASSWORD_CONFIRM,
                    section = SettingsSection.ACCESS,
                    message = "Passwords do not match.",
                )
            }
        }
        validateHostnames(
            rawHostnames = form[KEY_NZBCAST_HOSTNAMES],
            errors = errors,
        )
    }

    private fun validateHostnames(
        rawHostnames: String?,
        errors: MutableList<FieldError>,
    ) {
        if (rawHostnames.hasLineBreak() || rawHostnames.hasControlCharacters()) {
            errors += FieldError(
                field = KEY_NZBCAST_HOSTNAMES,
                section = SettingsSection.ACCESS,
                message = "Hostnames must not contain control characters.",
            )
            return
        }
        if (rawHostnames.isNullOrBlank()) return
        val invalid = rawHostnames
            .split(
                ',',
                ' ',
            )
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .firstOrNull { !it.isValidHostOrIp() }
        if (invalid != null) {
            errors += FieldError(
                field = KEY_NZBCAST_HOSTNAMES,
                section = SettingsSection.ACCESS,
                message = "Invalid hostname or IP address: $invalid.",
            )
        }
    }

    private fun validateIntRange(
        rawValue: String?,
        field: String,
        section: SettingsSection,
        label: String,
        range: IntRange,
        errors: MutableList<FieldError>,
        invalidRangeMessage: String = "$label must be a whole number from ${range.first} to ${range.last}.",
    ) {
        if (rawValue.hasLineBreak()) {
            errors += FieldError(
                field = field,
                section = section,
                message = "$label must not contain line breaks.",
            )
            return
        }
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        val parsed = if (trimmed.all { it.isDigit() }) trimmed.toIntOrNull() else null
        if (parsed == null || parsed !in range) {
            errors += FieldError(
                field = field,
                section = section,
                message = invalidRangeMessage,
            )
        }
    }

    private fun retainedIndexerKeyForSlot(
        row: IndexerFormRow,
        submittedUrl: String,
        saved: Map<String, String>,
    ): String? {
        val sourceSlot = row.sourceSlot ?: return null
        val savedUrlKey = indexerKey(
            slot = sourceSlot,
            suffix = SUFFIX_URL,
        )
        val savedUrl = saved[savedUrlKey]?.trim() ?: return null
        if (submittedUrl != savedUrl) return null
        val savedApiKey = indexerKey(
            slot = sourceSlot,
            suffix = SUFFIX_API_KEY,
        )
        return saved[savedApiKey]?.takeIf { it.isNotBlank() }
    }

    private fun retainedBlockPasswordForSlot(
        row: BlockFormRow,
        submittedHost: String,
        saved: Map<String, String>,
    ): String? {
        val sourceSlot = row.sourceSlot ?: return null
        val savedHostKey = blockKey(
            slot = sourceSlot,
            suffix = SUFFIX_HOST,
        )
        val savedHost = saved[savedHostKey]?.trim() ?: return null
        if (submittedHost != savedHost) return null
        val savedPasswordKey = blockKey(
            slot = sourceSlot,
            suffix = SUFFIX_PASS,
        )
        return saved[savedPasswordKey]?.takeIf { it.isNotBlank() }
    }

    private fun discoverIndexerSlots(form: Parameters): List<Int> {
        val slots = sortedSetOf<Int>()
        for (name in form.names()) {
            if (name in PRIMARY_INDEXER_FIELDS) {
                slots += 1
                continue
            }
            val match = EXTRA_INDEXER_FIELD_PATTERN.matchEntire(name)
                ?: CLEAR_EXTRA_INDEXER_PATTERN.matchEntire(name)
                ?: continue
            val slot = match.groupValues[1].toIntOrNull() ?: continue
            if (slot >= 2) slots += slot
        }
        return slots.toList()
    }

    private fun discoverBlockSlots(form: Parameters): List<Int> {
        val slots = sortedSetOf<Int>()
        for (name in form.names()) {
            val match = BLOCK_FIELD_PATTERN.matchEntire(name)
                ?: CLEAR_BLOCK_PASS_PATTERN.matchEntire(name)
                ?: continue
            val slot = match.groupValues[1].toIntOrNull() ?: continue
            if (slot >= 1) slots += slot
        }
        return slots.toList()
    }
}

internal fun validateSettingsForm(
    form: Parameters,
    saved: Map<String, String>,
): SettingsValidationResult = SettingsValidator.validate(
    form = form,
    saved = saved,
)

internal fun String.isValidHttpUrl(): Boolean {
    if (isEmpty() || any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return false
    val lower = lowercase()
    if (!lower.startsWith(HTTP_SCHEME_PREFIX) && !lower.startsWith(HTTPS_SCHEME_PREFIX)) return false
    val uri = runCatching { URI(this) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != HTTP_SCHEME && scheme != HTTPS_SCHEME) return false
    val rawHost = uri.host?.takeIf { it.isNotBlank() } ?: return false
    val host = if (rawHost.startsWith('[') && rawHost.endsWith(']')) {
        val bare = rawHost.substring(
            1,
            rawHost.length - 1,
        )
        if (':' !in bare) return false
        bare
    } else {
        rawHost
    }
    if (!host.isValidHostOrIp()) return false
    if (uri.port != -1 && uri.port !in MIN_PORT..MAX_PORT) return false
    return true
}

internal fun String.isValidHostOrIp(): Boolean {
    if (isEmpty() || length > MAX_HOSTNAME_LENGTH) return false
    if (any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return false
    if ("://" in this || '/' in this || '?' in this || '#' in this || '@' in this) return false
    if ('[' in this || ']' in this) return false
    if (':' in this) return isValidBareIpv6()
    if (all { it.isDigit() || it == '.' } && '.' in this) return isValidIpv4()
    return isValidHostname()
}

private fun String.isValidIpv4(): Boolean {
    val parts = split('.')
    if (parts.size != IPV4_OCTET_COUNT) return false
    return parts.all { part ->
        part.isNotEmpty() &&
            part.length <= MAX_IPV4_OCTET_DIGITS &&
            part.all { it.isDigit() } &&
            (part.toIntOrNull() in 0..MAX_IPV4_OCTET)
    }
}

private fun String.isValidBareIpv6(): Boolean {
    val zoneIndex = indexOf('%')
    val address = if (zoneIndex >= 0) {
        val zone = substring(zoneIndex + 1)
        if (zone.isEmpty() || !IPV6_ZONE.matches(zone)) return false
        substring(
            0,
            zoneIndex,
        )
    } else {
        this
    }
    if (address.isEmpty()) return false
    if (address.startsWith(':') && !address.startsWith("::")) return false
    if (address.endsWith(':') && !address.endsWith("::")) return false

    val halves = address.split("::")
    if (halves.size > 2) return false
    val hasCompression = halves.size == 2
    val left = if (halves[0].isEmpty()) emptyList() else halves[0].split(':')
    val right = if (halves.size == 2 && halves[1].isNotEmpty()) halves[1].split(':') else emptyList()

    val tailGroups = if (right.isNotEmpty()) right else left
    val hasEmbeddedIpv4 = tailGroups.lastOrNull()?.contains('.') == true
    val hexGroups = if (hasEmbeddedIpv4) {
        if (!tailGroups.last().isValidIpv4()) return false
        if (right.isNotEmpty()) left + right.dropLast(1) else left.dropLast(1)
    } else {
        left + right
    }

    if (hexGroups.any { !IPV6_HEXTET.matches(it) }) return false
    val totalGroups = hexGroups.size + if (hasEmbeddedIpv4) IPV4_GROUP_COUNT else 0
    return if (hasCompression) totalGroups < IPV6_TOTAL_GROUPS else totalGroups == IPV6_TOTAL_GROUPS
}

private fun String.isValidHostname(): Boolean {
    if (startsWith('.') || endsWith('.')) return false
    if (all { it.isDigit() }) return false
    return split('.').all { label ->
        label.length in 1..MAX_HOSTNAME_LABEL_LENGTH && HOSTNAME_LABEL.matches(label)
    }
}

private fun MutableMap<String, String>.putOrRemove(
    key: String,
    value: String,
) {
    if (value.isEmpty()) {
        this -= key
    } else {
        this[key] = value
    }
}

private const val MAX_HOSTNAME_LENGTH = 253
private const val MAX_HOSTNAME_LABEL_LENGTH = 63
private const val IPV4_OCTET_COUNT = 4
private const val MAX_IPV4_OCTET_DIGITS = 3
private const val MAX_IPV4_OCTET = 255
private const val IPV6_TOTAL_GROUPS = 8
private const val IPV4_GROUP_COUNT = 2
private const val HTTP_SCHEME = "http"
private const val HTTPS_SCHEME = "https"
private const val HTTP_SCHEME_PREFIX = "http://"
private const val HTTPS_SCHEME_PREFIX = "https://"

private val PLAIN_SCALAR_KEYS = listOf(
    KEY_NZBCAST_LANGUAGE,
    KEY_NZBCAST_SUBTITLE_LANGUAGE,
    KEY_NZBCAST_SUBTITLES,
    KEY_NZBCAST_MAX_QUALITY,
    KEY_USENET_HOST,
    KEY_USENET_PORT,
    KEY_USENET_USER,
    KEY_USENET_CONNECTIONS,
    KEY_NZBCAST_HOSTNAMES,
)

private val OPTIONAL_REMOVABLE_KEYS = setOf(
    KEY_NZBCAST_MAX_QUALITY,
    KEY_USENET_PORT,
    KEY_USENET_USER,
    KEY_USENET_CONNECTIONS,
    KEY_NZBCAST_HOSTNAMES,
)

private val PRIMARY_INDEXER_FIELDS = setOf(
    indexerKey(
        slot = 1,
        suffix = SUFFIX_URL,
    ),
    indexerKey(
        slot = 1,
        suffix = SUFFIX_API_KEY,
    ),
    indexerKey(
        slot = 1,
        suffix = SUFFIX_NAME,
    ),
    indexerKey(
        slot = 1,
        suffix = SUFFIX_ENABLED,
    ),
    indexerKey(
        slot = 1,
        suffix = SUFFIX_TIMEOUT,
    ),
    indexerKey(
        slot = 1,
        suffix = SUFFIX_SOURCE_SLOT,
    ),
    indexerKey(
        slot = 1,
        suffix = SUFFIX_API_KEY,
    ).clearKey(),
)

private val INDEXER_PERSISTED_SUFFIXES = listOf(
    SUFFIX_URL,
    SUFFIX_API_KEY,
    SUFFIX_NAME,
    SUFFIX_ENABLED,
    SUFFIX_TIMEOUT,
).joinToString("|")

private val INDEXER_FORM_SUFFIXES = listOf(
    SUFFIX_URL,
    SUFFIX_API_KEY,
    SUFFIX_NAME,
    SUFFIX_ENABLED,
    SUFFIX_TIMEOUT,
    SUFFIX_SOURCE_SLOT,
).joinToString("|")

private val BLOCK_PERSISTED_SUFFIXES = listOf(
    SUFFIX_HOST,
    SUFFIX_PORT,
    SUFFIX_TLS,
    SUFFIX_USER,
    SUFFIX_PASS,
    SUFFIX_CONNECTIONS,
    SUFFIX_ENABLED,
).joinToString("|")

private val BLOCK_FORM_SUFFIXES = listOf(
    SUFFIX_HOST,
    SUFFIX_PORT,
    SUFFIX_TLS,
    SUFFIX_USER,
    SUFFIX_PASS,
    SUFFIX_CONNECTIONS,
    SUFFIX_ENABLED,
    SUFFIX_SOURCE_SLOT,
).joinToString("|")

private val EXTRA_INDEXER_FIELD_PATTERN =
    Regex("""${INDEXER_PREFIX}(\d+)_($INDEXER_FORM_SUFFIXES)""")

private val CLEAR_EXTRA_INDEXER_PATTERN =
    Regex("""${CLEAR_PREFIX}${INDEXER_PREFIX}(\d+)_$SUFFIX_API_KEY""")

private val INDEXER_KEY_PATTERN =
    Regex("""${INDEXER_PREFIX}(?:\d+_)?($INDEXER_PERSISTED_SUFFIXES)""")

private val BLOCK_FIELD_PATTERN =
    Regex("""${BLOCK_PREFIX}(\d+)_($BLOCK_FORM_SUFFIXES)""")

private val CLEAR_BLOCK_PASS_PATTERN =
    Regex("""${CLEAR_PREFIX}${BLOCK_PREFIX}(\d+)_$SUFFIX_PASS""")

private val BLOCK_KEY_PATTERN =
    Regex("""${BLOCK_PREFIX}\d+_($BLOCK_PERSISTED_SUFFIXES)""")

private val IPV6_HEXTET = Regex("""[0-9a-fA-F]{1,4}""")
private val IPV6_ZONE = Regex("""[0-9a-zA-Z._-]+""")
private val HOSTNAME_LABEL = Regex("""[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?""")
