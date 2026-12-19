package nzbcast.server.logs

import nzbcast.server.createOwnerOnlyFile
import nzbcast.server.restrictToOwner
import nzbcast.shared.LogLine
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.readLines

/**
 * The server's recent log lines, kept in memory for the Logs page and written to a rolling [file]: past
 * [maxFileBytes] it becomes [file].1, replacing the one before, so at most two files' worth stays on disk. A start
 * reads both back, so a restart (as saving settings does) keeps the lines that led up to it.
 */
class LogBuffer(
    private val file: Path,
    private val capacity: Int = 2000,
    private val maxFileBytes: Long = 1_000_000,
    private val clock: () -> LocalTime = LocalTime::now,
) {
    private val lines = ArrayDeque<LogLine>()
    private var nextSeq = 0L

    init {
        Files.createDirectories(file.parent)
        // Older servers made these readable by everyone.
        listOf(rolled(), file)
            .filter { it.exists() }
            .forEach(::restrictToOwner)
        listOf(rolled(), file)
            .filter { it.exists() }
            .flatMap { it.readLines() }
            .takeLast(capacity)
            .forEach { stored ->
                remember(
                    time = stored.substringBefore('\t'),
                    text = stored.substringAfter('\t'),
                )
            }
    }

    @Synchronized
    fun add(text: String) {
        val time = clock().format(TIME)
        val safe = text.redacted()
        remember(
            time = time,
            text = safe,
        )
        if (file.exists() && file.fileSize() > maxFileBytes) {
            Files.move(file, rolled(), StandardCopyOption.REPLACE_EXISTING)
        }
        if (!file.exists()) createOwnerOnlyFile(file)
        Files.writeString(file, "$time\t$safe\n", StandardOpenOption.APPEND)
    }

    /**
     * Forgets every line, in memory and on disk. Numbering goes on, so a viewer asking after its last line gets only
     * new ones.
     */
    @Synchronized
    fun clear() {
        lines.clear()
        Files.deleteIfExists(file)
        Files.deleteIfExists(rolled())
    }

    /**
     * The lines after [seq]. A [seq] past the newest line comes from before a restart, which numbers lines from zero
     * again, so it gets every line.
     */
    @Synchronized
    fun after(seq: Long): List<LogLine> = if (seq >= nextSeq) lines.toList() else lines.filter { it.seq > seq }

    private fun remember(
        time: String,
        text: String,
    ) {
        lines.addLast(
            LogLine(
                seq = nextSeq++,
                time = time,
                text = text,
            ),
        )
        if (lines.size > capacity) lines.removeFirst()
    }

    private fun rolled(): Path = file.resolveSibling("${file.fileName}.1")
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")

private const val SECRET_NAME = "api_?key|token|pass(?:word)?|pw"

/** A quoted secret, as in a client's `Token="..."` header or a JSON body's `"Pw":"..."`. */
private val QUOTED_SECRET = Regex("""(?i)($SECRET_NAME)(="|"\s*:\s*")[^"]*""")

/** A secret in a URL or a message, such as an indexer's ?apikey=... or USENET_PASS=... */
private val PLAIN_SECRET = Regex("""(?i)($SECRET_NAME)=[^"&\s]+""")

/** The line with its keys, tokens and passwords hidden. */
internal fun String.redacted(): String = this
    .replace(QUOTED_SECRET) { "${it.groupValues[1]}${it.groupValues[2]}***" }
    .replace(PLAIN_SECRET) { "${it.groupValues[1]}=***" }

/** The error's message (or class name if missing) with keys, tokens and passwords hidden. */
internal fun Throwable.redactedMessage(): String = (message ?: this::class.simpleName.orEmpty()).redacted()
