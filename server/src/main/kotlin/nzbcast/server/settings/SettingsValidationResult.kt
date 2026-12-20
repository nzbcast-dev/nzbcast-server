package nzbcast.server.settings

/** Result of validating a submitted settings form, including parsed dynamic rows for re-rendering on failure. */
internal data class SettingsValidationResult(
    val errors: List<FieldError>,
    val indexers: List<IndexerFormRow>,
    val blocks: List<BlockFormRow>,
) {
    val isValid: Boolean get() = errors.isEmpty()

    val firstErrorSection: SettingsSection? get() = errors.firstOrNull()?.section

    fun errorsForField(field: String): List<String> =
        errors.filter { it.field == field }.map { it.message }

    fun errorCountForSection(section: SettingsSection): Int =
        errors.count { it.section == section }
}
