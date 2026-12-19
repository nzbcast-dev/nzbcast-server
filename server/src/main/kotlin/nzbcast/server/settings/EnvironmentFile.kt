package nzbcast.server.settings

import nzbcast.server.createOwnerOnlyFile
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.writeText

internal fun readEnvironment(file: Path): Map<String, String> = if (!file.exists()) {
    emptyMap()
} else {
    file.readLines()
        .filter { '=' in it && !it.trimStart().startsWith("#") }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=') }
}

/** Keeps lines this form does not manage, in place, drops the [removed] names, and replaces or appends the rest. */
internal fun writeEnvironment(
    file: Path,
    values: Map<String, String>,
    removed: Set<String> = emptySet(),
) {
    val existing = (if (file.exists()) file.readLines() else emptyList())
        .filterNot { line -> '=' in line && line.substringBefore('=').trim() in removed }
    val written = mutableSetOf<String>()
    val lines = existing.map { line ->
        val name = line.substringBefore('=').trim()
        if ('=' in line && name in values) {
            written += name
            "$name=${values.getValue(name)}"
        } else {
            line
        }
    } + values.filterKeys { it !in written }.map { [name, value] -> "$name=$value" }
    if (!file.exists()) {
        createOwnerOnlyFile(file)
    }
    file.writeText(lines.joinToString(separator = "\n", postfix = "\n"))
}

/** A value on one line, as server.env holds it. */
internal fun String.clean(): String = trim().filterNot { it == '\n' || it == '\r' }
