package nzbcast.server.settings

/** One validation error tied to a form field and its UI section tab. */
internal data class FieldError(
    val field: String,
    val section: SettingsSection,
    val message: String,
)
