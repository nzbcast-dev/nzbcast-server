package nzbcast.server.settings

/** A top-level tab on the settings page. */
internal enum class SettingsSection(
    val id: String,
    val label: String,
) {
    CATALOG(
        id = "catalog",
        label = "Metadata & Playback",
    ),
    INDEXERS(
        id = "indexers",
        label = "Indexers",
    ),
    USENET(
        id = "usenet",
        label = "Usenet Servers",
    ),
    ACCESS(
        id = "access",
        label = "Access & Network",
    ),
}
