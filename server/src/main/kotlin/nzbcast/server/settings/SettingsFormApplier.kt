package nzbcast.server.settings

import io.ktor.http.Parameters
import nzbcast.server.catalog.TrendingSource

/**
 * Applies [form] onto [saved] for server.env persistence.
 *
 * Supports both full UI submissions (carrying [SettingsValidator.INDEXERS_MANAGED_MARKER] /
 * [SettingsValidator.BLOCKS_MANAGED_MARKER], which compact and remove deleted rows) and partial test/legacy
 * submissions that omit unmanaged sections.
 */
internal fun applySettingsFormValues(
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

    form.trendingSourcesOrNull()?.let { sources ->
        values.putOrRemove(
            key = KEY_NZBCAST_TRENDING_SOURCES,
            value = TrendingSource.toSetting(sources),
        )
    }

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
    if (SettingsValidator.INDEXERS_MANAGED_MARKER in form.names()) {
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
    if (SettingsValidator.BLOCKS_MANAGED_MARKER in form.names()) {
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

private val PLAIN_SCALAR_KEYS = listOf(
    KEY_NZBCAST_LANGUAGE,
    KEY_NZBCAST_SUBTITLE_LANGUAGE,
    KEY_NZBCAST_SUBTITLES,
    KEY_NZBCAST_MAX_QUALITY,
    KEY_NZBCAST_REGION,
    KEY_USENET_HOST,
    KEY_USENET_PORT,
    KEY_USENET_USER,
    KEY_USENET_CONNECTIONS,
    KEY_NZBCAST_HOSTNAMES,
)

private val OPTIONAL_REMOVABLE_KEYS = setOf(
    KEY_NZBCAST_MAX_QUALITY,
    KEY_NZBCAST_REGION,
    KEY_USENET_PORT,
    KEY_USENET_USER,
    KEY_USENET_CONNECTIONS,
    KEY_NZBCAST_HOSTNAMES,
)

private val INDEXER_PERSISTED_SUFFIXES = listOf(
    SUFFIX_URL,
    SUFFIX_API_KEY,
    SUFFIX_NAME,
    SUFFIX_ENABLED,
    SUFFIX_TIMEOUT,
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

private val INDEXER_KEY_PATTERN =
    Regex("""${INDEXER_PREFIX}(?:\d+_)?($INDEXER_PERSISTED_SUFFIXES)""")

private val BLOCK_KEY_PATTERN =
    Regex("""${BLOCK_PREFIX}\d+_($BLOCK_PERSISTED_SUFFIXES)""")
