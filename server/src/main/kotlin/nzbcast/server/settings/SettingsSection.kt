package nzbcast.server.settings

/** A card on the settings form: related fields under one heading, with a line saying what they are for. */
internal class SettingsSection(
    val title: String,
    val description: String,
    val fields: List<Field>,
)
