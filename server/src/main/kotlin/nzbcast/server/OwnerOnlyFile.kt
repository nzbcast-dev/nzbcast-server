package nzbcast.server

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

private val OWNER_ONLY = PosixFilePermissions.fromString("rw-------")

/** True when [file]'s filesystem supports POSIX permissions (Linux, macOS, BSD). */
internal fun isPosix(file: Path): Boolean = "posix" in file.fileSystem.supportedFileAttributeViews()

/**
 * Creates [file] and restricts access to its owner, creating parent directories if needed. Uses POSIX mode 0600 when
 * supported; on non-POSIX filesystems (such as Windows NTFS) the `File` permission fallback is best-effort only and
 * does not strip inherited ACLs.
 */
internal fun createOwnerOnlyFile(file: Path) {
    file.parent?.let { Files.createDirectories(it) }
    if (isPosix(file)) {
        Files.createFile(file, PosixFilePermissions.asFileAttribute(OWNER_ONLY))
        return
    }
    Files.createFile(file)
    restrictToOwner(file)
}

/** Restricts an existing [file] to its owner (POSIX 0600 when supported, best-effort fallback otherwise). */
internal fun restrictToOwner(file: Path) {
    if (isPosix(file)) {
        Files.setPosixFilePermissions(file, OWNER_ONLY)
        return
    }
    val raw = file.toFile()
    raw.setReadable(false, false)
    raw.setReadable(true, true)
    raw.setWritable(false, false)
    raw.setWritable(true, true)
}
