package nzbcast.server

import nzbcast.server.sources.LanguagePreferences
import nzbcast.server.settings.readEnvironment
import nzbcast.server.sources.Language
import io.github.carterhudson.usenet.NntpServer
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
    val usenet: NntpServer,
    /**
     * Servers for articles [usenet] has lost, asked in order: block accounts on other backbones, or one provider's
     * servers in other regions, where different takedown laws may have left the article in place.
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
            osName: String = System.getProperty("os.name").orEmpty(),
        ): Settings {
            val home = processEnvironment["HOME"]?.takeIf { it.isNotBlank() }
                ?: processEnvironment["USERPROFILE"]?.takeIf { it.isNotBlank() }
                ?: System.getProperty("user.home")
            val environmentFile = defaultConfigDir(
                environment = processEnvironment,
                home = home,
                osName = osName,
            ).resolve("server.env")
            val environment = readEnvironment(environmentFile) + processEnvironment
            val missing = mutableListOf<String>()
            fun required(name: String) = environment[name]?.takeIf { it.isNotBlank() } ?: "".also { missing += name }
            return Settings(
                tmdbReadToken = required("TMDB_READ_TOKEN"),
                omdbApiKey = environment["OMDB_API_KEY"]?.takeIf { it.isNotBlank() },
                indexers = listOf(
                    IndexerSettings(
                        url = required("NEWZNAB_URL").trim(),
                        apiKey = required("NEWZNAB_API_KEY").trim(),
                    ),
                ) + indexerNumbers(environment).map { number ->
                    IndexerSettings(
                        url = environment.getValue("NEWZNAB_${number}_URL").trim(),
                        apiKey = environment["NEWZNAB_${number}_API_KEY"].orEmpty().trim(),
                    )
                },
                languages = LanguagePreferences(
                    audio = Language.audioSetting(environment["NZBCAST_LANGUAGE"]),
                    subtitles = Language.subtitleSetting(
                        code = environment["NZBCAST_SUBTITLE_LANGUAGE"],
                        audio = Language.audioSetting(environment["NZBCAST_LANGUAGE"]),
                    ),
                    subtitlesAlways = environment["NZBCAST_SUBTITLES"]?.trim() == "always",
                ),
                usenet = NntpServer(
                    host = required("USENET_HOST").trim(),
                    port = environment["USENET_PORT"]?.trim()?.toIntOrNull() ?: 563,
                    username = environment["USENET_USER"]?.takeIf { it.isNotBlank() },
                    password = environment["USENET_PASS"]?.takeIf { it.isNotBlank() },
                    connections = environment["USENET_CONNECTIONS"]?.trim()?.toIntOrNull() ?: 20,
                ),
                usenetBlocks = blockNumbers(environment).map { number ->
                    val prefix = "USENET_BLOCK_$number"
                    NntpServer(
                        host = environment.getValue("${prefix}_HOST").trim(),
                        port = environment["${prefix}_PORT"]?.trim()?.toIntOrNull() ?: 563,
                        username = environment["${prefix}_USER"]?.takeIf { it.isNotBlank() },
                        password = environment["${prefix}_PASS"]?.takeIf { it.isNotBlank() },
                        connections = environment["${prefix}_CONNECTIONS"]?.trim()?.toIntOrNull() ?: 10,
                    )
                },
                password = environment["NZBCAST_PASSWORD"]?.takeIf { it.isNotBlank() },
                hostNames = environment["NZBCAST_HOSTNAMES"]
                    .orEmpty()
                    .split(',', ' ')
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() },
                libraryFile = defaultDataDir(
                    environment = environment,
                    home = home,
                    osName = osName,
                ).resolve("library.db"),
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
    environment["NZBCAST_CONFIG_DIR"]?.takeIf { it.isNotBlank() }?.let { return Path(it) }
    if (osName.startsWith("windows", ignoreCase = true)) {
        val base = environment["APPDATA"]?.takeIf { it.isNotBlank() } ?: "$home/AppData/Roaming"
        return Path(base, "nzbcast")
    }
    val base = environment["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.config"
    return Path(base, "nzbcast")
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
    environment["NZBCAST_DATA_DIR"]?.takeIf { it.isNotBlank() }?.let { return Path(it) }
    if (osName.startsWith("windows", ignoreCase = true)) {
        val base = environment["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: "$home/AppData/Local"
        return Path(base, "nzbcast")
    }
    val base = environment["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share"
    return Path(base, "nzbcast")
}

private val BLOCK_HOST = Regex("USENET_BLOCK_(\\d+)_HOST")

private val EXTRA_INDEXER_URL = Regex("NEWZNAB_(\\d+)_URL")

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
