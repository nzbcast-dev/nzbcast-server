package nzbcast.server.settings

import nzbcast.server.sources.Language

/**
 * One value in server.env, as the settings form shows it. Secrets are never sent back to the browser. A field with
 * [choices] (value to label) is a drop-down. [hint] is a line of help under the field, and [placeholder] shows what a
 * blank field means. [columns] is how many of its section's six columns the field spans on a wide screen.
 */
internal class Field(
    val name: String,
    val label: String,
    val secret: Boolean,
    val hint: String? = null,
    val placeholder: String? = null,
    val choices: List<Pair<String, String>> = emptyList(),
    val columns: Int = 6,
)

/** A Usenet account's fields, named PREFIX_HOST and so on, laid out as host and port, then user and password. */
private fun usenetAccount(
    prefix: String,
    defaultConnections: Int,
): List<Field> = listOf(
    Field(name = "${prefix}_HOST", label = "Host", secret = false, columns = 4),
    Field(name = "${prefix}_PORT", label = "Port", secret = false, placeholder = "563", columns = 2),
    // 563 is TLS and 119 plain text; the client picks from the port.
    Field(name = "${prefix}_USER", label = "User", secret = false, columns = 3),
    Field(name = "${prefix}_PASS", label = "Password", secret = true, columns = 3),
    Field(
        name = "${prefix}_CONNECTIONS",
        label = "Connections",
        secret = false,
        placeholder = "$defaultConnections",
        hint = "Your plan's limit at most.",
        columns = 2,
    ),
)

/**
 * The block account form's fields: they fill the Add row, not server.env, which takes them as USENET_BLOCK_1_HOST and
 * so on once added.
 */
internal val NEW_BLOCK_FIELDS = usenetAccount(
    prefix = "NEW_BLOCK",
    defaultConnections = 10,
)

internal val SECTIONS = listOf(
    SettingsSection(
        title = "Password",
        description = "Asked for by this page, the logs and apps signing in, with any user name.",
        fields = listOf(
            Field(
                name = "NZBCAST_PASSWORD",
                label = "Password",
                secret = true,
                hint = "Blank keeps the current one. Forgot it? Delete NZBCAST_PASSWORD from server.env and restart " +
                    "the server to set a new one.",
            ),
        ),
    ),
    SettingsSection(
        title = "Catalog",
        description = "Titles, artwork and ratings.",
        fields = listOf(
            Field(
                name = "TMDB_READ_TOKEN",
                label = "TMDB read access token",
                secret = true,
                hint = "From themoviedb.org: Settings, API, \"API Read Access Token\".",
            ),
            Field(
                name = "OMDB_API_KEY",
                label = "OMDb API key",
                secret = true,
                hint = "Optional. Adds Rotten Tomatoes ratings.",
            ),
        ),
    ),
    SettingsSection(
        title = "Indexer",
        description = "Where releases are found.",
        fields = listOf(
            Field(
                name = "NEWZNAB_URL",
                label = "API address",
                secret = false,
                placeholder = "https://api.nzbgeek.info/api",
                hint = "Any Newznab indexer, such as NZBgeek, NZBFinder, DrunkenSlug or NZBPlanet. Usually ends in " +
                    "/api.",
            ),
            Field(
                name = "NEWZNAB_API_KEY",
                label = "API key",
                secret = true,
                hint = "On the indexer's site, in your profile or account page.",
            ),
        ),
    ),
    SettingsSection(
        title = "Usenet provider",
        description = "Where releases stream from.",
        fields = usenetAccount(
            prefix = "USENET",
            defaultConnections = 20,
        ),
    ),
    SettingsSection(
        title = "Languages",
        description = "Audio also picks releases dubbed in it. Subtitles show whenever the audio is in another " +
            "language.",
        fields = listOf(
            Field(
                name = "NZBCAST_LANGUAGE",
                label = "Audio",
                secret = false,
                choices = listOf("" to "Original language") + Language.entries.map { it.code to it.label },
                columns = 3,
            ),
            Field(
                name = "NZBCAST_SUBTITLE_LANGUAGE",
                label = "Subtitles in",
                secret = false,
                choices = Language.entries.map { it.code to it.label },
                columns = 3,
            ),
            Field(
                name = "NZBCAST_SUBTITLES",
                label = "Show subtitles",
                secret = false,
                choices = listOf(
                    "" to "When the audio is in another language",
                    "always" to "Always",
                ),
            ),
        ),
    ),
)

internal val FIELDS: List<Field> = SECTIONS.flatMap { it.fields }
