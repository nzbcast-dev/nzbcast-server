package nzbcast.server.settings

import io.ktor.http.Parameters
import nzbcast.server.catalog.TrendingSource
import nzbcast.server.logs.redacted
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal const val REDACTED_SECRET_MASK = "***"
internal const val ALWAYS_SUBTITLE_MODE = "always"
internal const val INDEXERS_ERROR_FIELD = "INDEXERS"

internal const val CLEAR_PREFIX = "CLEAR_"
internal const val INDEXER_PREFIX = "NEWZNAB_"
internal const val BLOCK_PREFIX = "USENET_BLOCK_"

internal const val SUFFIX_NAME = "NAME"
internal const val SUFFIX_URL = "URL"
internal const val SUFFIX_API_KEY = "API_KEY"
internal const val SUFFIX_ENABLED = "ENABLED"
internal const val SUFFIX_TIMEOUT = "TIMEOUT"
internal const val SUFFIX_SOURCE_SLOT = "SOURCE_SLOT"
internal const val SUFFIX_HOST = "HOST"
internal const val SUFFIX_PORT = "PORT"
internal const val SUFFIX_TLS = "TLS"
internal const val SUFFIX_USER = "USER"
internal const val SUFFIX_PASS = "PASS"
internal const val SUFFIX_CONNECTIONS = "CONNECTIONS"

internal const val DEFAULT_USENET_PORT = 563
internal const val PLAIN_NNTP_PORT = 119
internal const val MIN_PORT = 1
internal const val MAX_PORT = 65535
internal const val DEFAULT_USENET_CONNECTIONS = 20
internal const val DEFAULT_BLOCK_CONNECTIONS = 10
internal const val MIN_CONNECTIONS = 1
internal const val MAX_CONNECTIONS = 200
internal const val DEFAULT_INDEXER_TIMEOUT_SECONDS = 15
internal const val MIN_INDEXER_TIMEOUT_SECONDS = 3
internal const val MAX_INDEXER_TIMEOUT_SECONDS = 120

internal const val KEY_TMDB_READ_TOKEN = "TMDB_READ_TOKEN"
internal const val KEY_OMDB_API_KEY = "OMDB_API_KEY"
internal const val KEY_NZBCAST_LANGUAGE = "NZBCAST_LANGUAGE"
internal const val KEY_NZBCAST_SUBTITLE_LANGUAGE = "NZBCAST_SUBTITLE_LANGUAGE"
internal const val KEY_NZBCAST_SUBTITLES = "NZBCAST_SUBTITLES"
internal const val KEY_NZBCAST_MAX_QUALITY = "NZBCAST_MAX_QUALITY"
internal const val KEY_NZBCAST_PREWARM_NEXT_EPISODE = "NZBCAST_PREWARM_NEXT_EPISODE"
internal const val KEY_NZBCAST_REGION = "NZBCAST_REGION"
internal const val KEY_NZBCAST_TRENDING_SOURCES = "NZBCAST_TRENDING_SOURCES"
internal const val KEY_USENET_HOST = "USENET_HOST"
internal const val KEY_USENET_PORT = "USENET_PORT"
internal const val KEY_USENET_TLS = "USENET_TLS"
internal const val KEY_USENET_USER = "USENET_USER"
internal const val KEY_USENET_PASS = "USENET_PASS"
internal const val KEY_USENET_CONNECTIONS = "USENET_CONNECTIONS"
internal const val KEY_NZBCAST_PASSWORD = "NZBCAST_PASSWORD"
internal const val KEY_NZBCAST_PASSWORD_CONFIRM = "NZBCAST_PASSWORD_CONFIRM"
internal const val KEY_NZBCAST_HOSTNAMES = "NZBCAST_HOSTNAMES"

private const val NANOS_PER_MILLISECOND = 1_000_000L

private val TRUE_BOOLEAN_VALUES = setOf(
    "true",
    "on",
    "1",
    "yes",
)

private val FALSE_BOOLEAN_VALUES = setOf(
    "false",
    "off",
    "0",
    "no",
)

internal fun String?.hasLineBreak(): Boolean =
    this != null && ('\r' in this || '\n' in this)

internal fun String?.hasControlCharacters(): Boolean =
    this != null && any { it.code < 0x20 || it.code == 0x7f }

internal fun String.sanitizeSecrets(vararg secrets: String?): String {
    var sanitized = clean().redacted()
    for (secret in secrets) {
        val trimmed = secret?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        sanitized = sanitized.replace(
            oldValue = trimmed,
            newValue = REDACTED_SECRET_MASK,
        )
        val encoded = URLEncoder.encode(
            trimmed,
            StandardCharsets.UTF_8,
        )
        if (encoded.isNotEmpty()) {
            sanitized = sanitized.replace(
                oldValue = encoded,
                newValue = REDACTED_SECRET_MASK,
            )
        }
    }
    return sanitized
}

internal fun Long.elapsedMilliseconds(): Long =
    (System.nanoTime() - this) / NANOS_PER_MILLISECOND

internal fun indexerPrefix(slot: Int): String =
    if (slot == 1) INDEXER_PREFIX else "$INDEXER_PREFIX${slot}_"

internal fun indexerKey(
    slot: Int,
    suffix: String,
): String = "${indexerPrefix(slot)}$suffix"

internal fun blockPrefix(slot: Int): String =
    "$BLOCK_PREFIX${slot}_"

internal fun blockKey(
    slot: Int,
    suffix: String,
): String = "${blockPrefix(slot)}$suffix"

internal fun String.clearKey(): String =
    "$CLEAR_PREFIX$this"

internal fun String.parseBooleanFlag(): Boolean? = when (trim().lowercase()) {
    in TRUE_BOOLEAN_VALUES -> true
    in FALSE_BOOLEAN_VALUES -> false
    else -> null
}

/** The trending checkboxes that are ticked; null when the form does not have them. */
internal fun Parameters.trendingSourcesOrNull(): Set<TrendingSource>? =
    getAll(KEY_NZBCAST_TRENDING_SOURCES)?.mapNotNull(TrendingSource::fromCode)?.toSet()

internal fun Parameters.booleanOrNull(name: String): Boolean? =
    getAll(name)?.lastOrNull()?.parseBooleanFlag()

internal fun Parameters.isChecked(name: String): Boolean =
    booleanOrNull(name) == true
