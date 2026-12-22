package nzbcast.server.settings

import io.ktor.http.Parameters
import nzbcast.server.catalog.Region
import nzbcast.server.sources.Language
import nzbcast.server.sources.MaxQuality

/** Validates submitted settings forms and delegates parsing and server.env mapping to focused helpers. */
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

    fun applySettingsForm(
        form: Parameters,
        saved: Map<String, String>,
    ): Map<String, String> = applySettingsFormValues(
        form = form,
        saved = saved,
    )

    fun changedSettings(
        form: Parameters,
        saved: Map<String, String>,
    ): Map<String, String> = applySettingsForm(
        form = form,
        saved = saved,
    )

    fun indexerRowsFromEnvironment(values: Map<String, String>): List<IndexerFormRow> =
        nzbcast.server.settings.indexerRowsFromEnvironment(values)

    fun blockRowsFromEnvironment(values: Map<String, String>): List<BlockFormRow> =
        nzbcast.server.settings.blockRowsFromEnvironment(values)

    fun parseIndexerRows(form: Parameters): List<IndexerFormRow> =
        nzbcast.server.settings.parseIndexerRows(form)

    fun parseBlockRows(form: Parameters): List<BlockFormRow> =
        nzbcast.server.settings.parseBlockRows(form)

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
        val region = form[KEY_NZBCAST_REGION].orEmpty()
        if (region.hasLineBreak() || region.isNotBlank() && Region.fromCode(region) == null) {
            errors += FieldError(
                field = KEY_NZBCAST_REGION,
                section = SettingsSection.CATALOG,
                message = "Select a valid region.",
            )
        }
        if (form.trendingSourcesOrNull()?.isEmpty() == true) {
            errors += FieldError(
                field = KEY_NZBCAST_TRENDING_SOURCES,
                section = SettingsSection.CATALOG,
                message = "Select at least one service.",
            )
        }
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
}

internal fun validateSettingsForm(
    form: Parameters,
    saved: Map<String, String>,
): SettingsValidationResult = SettingsValidator.validate(
    form = form,
    saved = saved,
)
