package nzbcast.server

import io.github.carterhudson.usenet.NntpServer
import nzbcast.server.catalog.Region
import nzbcast.server.catalog.TrendingSource
import nzbcast.server.settings.ALWAYS_SUBTITLE_MODE
import nzbcast.server.settings.BLOCK_PREFIX
import nzbcast.server.settings.DEFAULT_BLOCK_CONNECTIONS
import nzbcast.server.settings.DEFAULT_INDEXER_TIMEOUT_SECONDS
import nzbcast.server.settings.DEFAULT_USENET_CONNECTIONS
import nzbcast.server.settings.DEFAULT_USENET_PORT
import nzbcast.server.settings.INDEXER_PREFIX
import nzbcast.server.settings.KEY_NZBCAST_HOSTNAMES
import nzbcast.server.settings.KEY_NZBCAST_LANGUAGE
import nzbcast.server.settings.KEY_NZBCAST_MAX_QUALITY
import nzbcast.server.settings.KEY_NZBCAST_PASSWORD
import nzbcast.server.settings.KEY_NZBCAST_PREWARM_NEXT_EPISODE
import nzbcast.server.settings.KEY_NZBCAST_REGION
import nzbcast.server.settings.KEY_NZBCAST_SUBTITLES
import nzbcast.server.settings.KEY_NZBCAST_SUBTITLE_LANGUAGE
import nzbcast.server.settings.KEY_NZBCAST_TRENDING_SOURCES
import nzbcast.server.settings.KEY_OMDB_API_KEY
import nzbcast.server.settings.KEY_TMDB_READ_TOKEN
import nzbcast.server.settings.KEY_USENET_CONNECTIONS
import nzbcast.server.settings.KEY_USENET_HOST
import nzbcast.server.settings.KEY_USENET_PASS
import nzbcast.server.settings.KEY_USENET_PORT
import nzbcast.server.settings.KEY_USENET_TLS
import nzbcast.server.settings.KEY_USENET_USER
import nzbcast.server.settings.MAX_INDEXER_TIMEOUT_SECONDS
import nzbcast.server.settings.MIN_INDEXER_TIMEOUT_SECONDS
import nzbcast.server.settings.PLAIN_NNTP_PORT
import nzbcast.server.settings.SUFFIX_API_KEY
import nzbcast.server.settings.SUFFIX_CONNECTIONS
import nzbcast.server.settings.SUFFIX_ENABLED
import nzbcast.server.settings.SUFFIX_HOST
import nzbcast.server.settings.SUFFIX_NAME
import nzbcast.server.settings.SUFFIX_PASS
import nzbcast.server.settings.SUFFIX_PORT
import nzbcast.server.settings.SUFFIX_TIMEOUT
import nzbcast.server.settings.SUFFIX_TLS
import nzbcast.server.settings.SUFFIX_URL
import nzbcast.server.settings.SUFFIX_USER
import nzbcast.server.settings.blockKey
import nzbcast.server.settings.indexerKey
import nzbcast.server.settings.parseBooleanFlag
import nzbcast.server.settings.readEnvironment
import nzbcast.server.sources.Language
import nzbcast.server.sources.LanguagePreferences
import nzbcast.server.sources.MaxQuality
import java.nio.file.Path
import kotlin.io.path.Path

/**
 * Everything the server needs from outside, read once at startup from [environmentFile] and the environment, which
 * wins. A missing required value starts the server anyway, listed in [missing], so the settings page can fill it in.
 */
data class Settings(
    val tmdbReadToken: String,
    val omdbApiKey: String?,
    /**
     * Searched together: NEWZNAB_URL and NEWZNAB_API_KEY first (required), then NEWZNAB_2_URL and NEWZNAB_2_API_KEY
     * and so on.
     */
    val indexers: List<IndexerSettings>,
    val languages: LanguagePreferences,
    val maxQuality: MaxQuality = MaxQuality.DEFAULT,
    val prewarmNextEpisode: Boolean = true,
    val region: Region = Region.DEFAULT,
    val trendingSources: Set<TrendingSource> = TrendingSource.ALL,
    val usenet: NntpServer,
    /**
     * Servers for articles [usenet] has lost, asked in order: block accounts on other backbones, or one provider's
     * servers in other regions, where different retention policies may have left the article in place.
     */
    val usenetBlocks: List<NntpServer>,
    /** NZBCAST_PASSWORD: asked for by the server's pages and by apps signing in; null until the first run sets it. */
    val password: String?,
    /**
     * NZBCAST_HOSTNAMES: more names the server answers to besides its addresses, localhost and the machine's name,
     * such as a Tailscale name or a reverse proxy's. Separated by commas or spaces.
     */
    val hostNames: List<String>,
    val libraryFile: Path,
    val environmentFile: Path,
    val missing: List<String>,
) {
    companion object {
        /**
         * The file is read here, not by systemd, which would take quotes and backslashes in a value as its own
         * syntax: the settings page writes each value as it was typed.
         */
        fun fromEnvironment(
            processEnvironment: Map<String, String> = System.getenv(),
            osName: String = System.getProperty(PROP_OS_NAME).orEmpty(),
        ): Settings {
            val home = processEnvironment[ENV_HOME]?.takeIf { it.isNotBlank() }
                ?: processEnvironment[ENV_USER_PROFILE]?.takeIf { it.isNotBlank() }
                ?: System.getProperty(PROP_USER_HOME)
            val environmentFile = defaultConfigDir(
                environment = processEnvironment,
                home = home,
                osName = osName,
            ).resolve(ENVIRONMENT_FILE_NAME)
            val environment = readEnvironment(environmentFile) + processEnvironment
            val missing = mutableListOf<String>()
            fun required(name: String): String =
                environment[name]?.takeIf { it.isNotBlank() } ?: "".also { missing += name }

            val usenetPort = environment[KEY_USENET_PORT]?.trim()?.toIntOrNull() ?: DEFAULT_USENET_PORT
            val primaryIndexer = indexerFromEnvironment(
                slot = 1,
                url = required(
                    indexerKey(
                        slot = 1,
                        suffix = SUFFIX_URL,
                    ),
                ),
                apiKey = required(
                    indexerKey(
                        slot = 1,
                        suffix = SUFFIX_API_KEY,
                    ),
                ),
                environment = environment,
            )
            val extraIndexers = indexerNumbers(environment).map { number ->
                indexerFromEnvironment(
                    slot = number,
                    url = environment.getValue(
                        indexerKey(
                            slot = number,
                            suffix = SUFFIX_URL,
                        ),
                    ),
                    apiKey = environment[
                        indexerKey(
                            slot = number,
                            suffix = SUFFIX_API_KEY,
                        ),
                    ].orEmpty(),
                    environment = environment,
                )
            }
            val audioLanguage = Language.audioSetting(environment[KEY_NZBCAST_LANGUAGE])
            return Settings(
                tmdbReadToken = required(KEY_TMDB_READ_TOKEN),
                omdbApiKey = environment[KEY_OMDB_API_KEY]?.takeIf { it.isNotBlank() },
                indexers = (listOf(primaryIndexer) + extraIndexers).filter { it.enabled },
                languages = LanguagePreferences(
                    audio = audioLanguage,
                    subtitles = Language.subtitleSetting(
                        code = environment[KEY_NZBCAST_SUBTITLE_LANGUAGE],
                        audio = audioLanguage,
                    ),
                    subtitlesAlways = environment[KEY_NZBCAST_SUBTITLES]?.trim() == ALWAYS_SUBTITLE_MODE,
                ),
                maxQuality = MaxQuality.fromSetting(environment[KEY_NZBCAST_MAX_QUALITY]),
                prewarmNextEpisode = environment[KEY_NZBCAST_PREWARM_NEXT_EPISODE].parseEnabled(),
                region = Region.fromSetting(environment[KEY_NZBCAST_REGION]),
                trendingSources = TrendingSource.fromSetting(environment[KEY_NZBCAST_TRENDING_SOURCES]),
                usenet = NntpServer(
                    host = required(KEY_USENET_HOST).trim(),
                    port = usenetPort,
                    tls = environment[KEY_USENET_TLS].parseTls(port = usenetPort),
                    username = environment[KEY_USENET_USER]?.takeIf { it.isNotBlank() },
                    password = environment[KEY_USENET_PASS]?.takeIf { it.isNotBlank() },
                    connections = environment[KEY_USENET_CONNECTIONS]?.trim()?.toIntOrNull()
                        ?: DEFAULT_USENET_CONNECTIONS,
                ),
                usenetBlocks = blockNumbers(environment).mapNotNull { number ->
                    val enabledKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_ENABLED,
                    )
                    if (!environment[enabledKey].parseEnabled()) return@mapNotNull null
                    val portKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_PORT,
                    )
                    val hostKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_HOST,
                    )
                    val tlsKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_TLS,
                    )
                    val userKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_USER,
                    )
                    val passKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_PASS,
                    )
                    val connectionsKey = blockKey(
                        slot = number,
                        suffix = SUFFIX_CONNECTIONS,
                    )
                    val port = environment[portKey]?.trim()?.toIntOrNull() ?: DEFAULT_USENET_PORT
                    NntpServer(
                        host = environment.getValue(hostKey).trim(),
                        port = port,
                        tls = environment[tlsKey].parseTls(port = port),
                        username = environment[userKey]?.takeIf { it.isNotBlank() },
                        password = environment[passKey]?.takeIf { it.isNotBlank() },
                        connections = environment[connectionsKey]?.trim()?.toIntOrNull()
                            ?: DEFAULT_BLOCK_CONNECTIONS,
                    )
                },
                password = environment[KEY_NZBCAST_PASSWORD]?.takeIf { it.isNotBlank() },
                hostNames = environment[KEY_NZBCAST_HOSTNAMES]
                    .orEmpty()
                    .split(
                        ',',
                        ' ',
                    )
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() },
                libraryFile = defaultDataDir(
                    environment = environment,
                    home = home,
                    osName = osName,
                ).resolve(LIBRARY_FILE_NAME),
                environmentFile = environmentFile,
                missing = missing,
            )
        }
    }
}

/**
 * Directory holding `server.env`. [environment] is checked for `NZBCAST_CONFIG_DIR`, then Windows `APPDATA`, then
 * `XDG_CONFIG_HOME` / `~/.config`.
 */
internal fun defaultConfigDir(
    environment: Map<String, String>,
    home: String,
    osName: String,
): Path {
    environment[ENV_CONFIG_DIR]?.takeIf { it.isNotBlank() }?.let { return Path(it) }
    val isWindows = osName.startsWith(
        prefix = OS_WINDOWS_PREFIX,
        ignoreCase = true,
    )
    if (isWindows) {
        val base = environment[ENV_APPDATA]?.takeIf { it.isNotBlank() } ?: "$home/AppData/Roaming"
        return Path(
            base,
            APP_DIRECTORY_NAME,
        )
    }
    val base = environment[ENV_XDG_CONFIG_HOME]?.takeIf { it.isNotBlank() } ?: "$home/.config"
    return Path(
        base,
        APP_DIRECTORY_NAME,
    )
}

/**
 * Directory holding `library.db`, logs, and `secret.key`. [environment] is checked for `NZBCAST_DATA_DIR`, then
 * Windows `LOCALAPPDATA`, then `XDG_DATA_HOME` / `~/.local/share`.
 */
internal fun defaultDataDir(
    environment: Map<String, String>,
    home: String,
    osName: String,
): Path {
    environment[ENV_DATA_DIR]?.takeIf { it.isNotBlank() }?.let { return Path(it) }
    val isWindows = osName.startsWith(
        prefix = OS_WINDOWS_PREFIX,
        ignoreCase = true,
    )
    if (isWindows) {
        val base = environment[ENV_LOCAL_APPDATA]?.takeIf { it.isNotBlank() } ?: "$home/AppData/Local"
        return Path(
            base,
            APP_DIRECTORY_NAME,
        )
    }
    val base = environment[ENV_XDG_DATA_HOME]?.takeIf { it.isNotBlank() } ?: "$home/.local/share"
    return Path(
        base,
        APP_DIRECTORY_NAME,
    )
}

/** The numbers of the block accounts in [environment] (USENET_BLOCK_1_HOST and so on) that have a host, in order. */
fun blockNumbers(environment: Map<String, String>): List<Int> = numbers(
    environment = environment,
    name = BLOCK_HOST,
)

/** The numbers of the extra indexers in [environment] (NEWZNAB_2_URL and so on) that have a URL, in order. */
fun indexerNumbers(environment: Map<String, String>): List<Int> = numbers(
    environment = environment,
    name = EXTRA_INDEXER_URL,
)

/** The numbers in the names matching [name] whose values are not blank, in order. */
private fun numbers(
    environment: Map<String, String>,
    name: Regex,
): List<Int> = environment
    .filter { [key, value] -> value.isNotBlank() && name.matches(key) }
    .keys
    .mapNotNull { key -> name.matchEntire(key)?.groupValues?.get(1)?.toIntOrNull() }
    .sorted()

internal fun String?.parseEnabled(): Boolean =
    this?.parseBooleanFlag() != false

internal fun String?.parseTimeoutSeconds(): Int =
    this?.trim()?.toIntOrNull()?.coerceIn(
        minimumValue = MIN_INDEXER_TIMEOUT_SECONDS,
        maximumValue = MAX_INDEXER_TIMEOUT_SECONDS,
    ) ?: DEFAULT_INDEXER_TIMEOUT_SECONDS

internal fun String?.parseTls(port: Int): Boolean =
    this?.trim()?.lowercase()?.toBooleanStrictOrNull() ?: (port != PLAIN_NNTP_PORT)

private fun indexerFromEnvironment(
    slot: Int,
    url: String,
    apiKey: String,
    environment: Map<String, String>,
): IndexerSettings {
    val nameKey = indexerKey(
        slot = slot,
        suffix = SUFFIX_NAME,
    )
    val enabledKey = indexerKey(
        slot = slot,
        suffix = SUFFIX_ENABLED,
    )
    val timeoutKey = indexerKey(
        slot = slot,
        suffix = SUFFIX_TIMEOUT,
    )
    return IndexerSettings(
        url = url.trim(),
        apiKey = apiKey.trim(),
        name = environment[nameKey]?.trim()?.takeIf { it.isNotEmpty() },
        enabled = environment[enabledKey].parseEnabled(),
        timeoutSeconds = environment[timeoutKey].parseTimeoutSeconds(),
    )
}

private const val APP_DIRECTORY_NAME = "nzbcast"
private const val PROP_OS_NAME = "os.name"
private const val PROP_USER_HOME = "user.home"
private const val ENV_HOME = "HOME"
private const val ENV_USER_PROFILE = "USERPROFILE"
private const val ENV_CONFIG_DIR = "NZBCAST_CONFIG_DIR"
private const val ENV_DATA_DIR = "NZBCAST_DATA_DIR"
private const val ENV_APPDATA = "APPDATA"
private const val ENV_LOCAL_APPDATA = "LOCALAPPDATA"
private const val ENV_XDG_CONFIG_HOME = "XDG_CONFIG_HOME"
private const val ENV_XDG_DATA_HOME = "XDG_DATA_HOME"
private const val OS_WINDOWS_PREFIX = "windows"
internal const val ENVIRONMENT_FILE_NAME = "server.env"
internal const val LIBRARY_FILE_NAME = "library.db"
internal const val LOG_FILE_NAME = "server.log"
internal const val SECRET_FILE_NAME = "secret.key"

private val BLOCK_HOST = Regex("${BLOCK_PREFIX}(\\d+)_$SUFFIX_HOST")
private val EXTRA_INDEXER_URL = Regex("${INDEXER_PREFIX}(\\d+)_$SUFFIX_URL")
