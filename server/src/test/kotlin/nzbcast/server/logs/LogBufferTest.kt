package nzbcast.server.logs

import nzbcast.server.isPosix
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalTime
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogBufferTest {
    private val noon = { LocalTime.NOON }

    @Test
    fun `lines after a seq come back in order and the oldest fall out`() {
        val logs = LogBuffer(
            file = createTempDirectory().resolve("server.log"),
            capacity = 3,
            clock = noon,
        )
        listOf("one", "two", "three", "four").forEach(logs::add)
        assertEquals(listOf("two", "three", "four"), logs.after(-1).map { it.text })
        assertEquals(listOf("four"), logs.after(2).map { it.text })
        assertEquals("12:00:00", logs.after(2).single().time)
    }

    @Test
    fun `a restart reads the lines back and a seq from before it gets them all`() {
        val file = createTempDirectory().resolve("server.log")
        val before = LogBuffer(file = file, clock = noon)
        repeat(5) { before.add("line $it") }
        val after = LogBuffer(file = file, clock = noon)
        after.add("started")
        assertEquals(
            expected = (0..4).map { "line $it" } + "started",
            actual = after.after(-1).map { it.text },
        )
        assertEquals(6, after.after(99).size)
    }

    @Test
    fun `a full file rolls over and both files are read back`() {
        val file = createTempDirectory().resolve("server.log")
        val logs = LogBuffer(file = file, maxFileBytes = 30, clock = noon)
        repeat(4) { logs.add("line $it") }
        assertTrue(file.resolveSibling("server.log.1").exists())
        assertEquals((0..3).map { "line $it" }, LogBuffer(file = file, clock = noon).after(-1).map { it.text })
    }

    @Test
    fun `keys and passwords are hidden`() {
        val logs = LogBuffer(file = createTempDirectory().resolve("server.log"), clock = noon)
        logs.add("GET https://indexer.example/api?t=search&apikey=abc123&q=x password=hunter2")
        assertEquals(
            expected = "GET https://indexer.example/api?t=search&apikey=***&q=x password=***",
            actual = logs.after(-1).single().text,
        )
    }

    @Test
    fun `quoted tokens and passwords in headers and JSON are hidden`() {
        val logs = LogBuffer(file = createTempDirectory().resolve("server.log"), clock = noon)
        logs.add("""Authorization: MediaBrowser Client="Swiftfin", Token="abc123"""")
        logs.add("""body {"Username":"me","Pw":"two words","HasPassword":true}""")
        assertEquals(
            expected = listOf(
                """Authorization: MediaBrowser Client="Swiftfin", Token="***"""",
                """body {"Username":"me","Pw":"***","HasPassword":true}""",
            ),
            actual = logs.after(-1).map { it.text },
        )
    }

    @Test
    fun `the journal gets each line with its secrets hidden too`() {
        val journal = ByteArrayOutputStream()
        val logs = LogBuffer(file = createTempDirectory().resolve("server.log"), clock = noon)
        PrintStream(LineTee(original = journal, logs = logs), true, Charsets.UTF_8).println("GET /api?apikey=abc123")
        assertEquals("GET /api?apikey=***\n", journal.toString(Charsets.UTF_8))
    }

    @Test
    fun `log files are readable by their owner only`() {
        val file = createTempDirectory().resolve("server.log")
        file.writeText("12:00:00\told\n")
        if (!isPosix(file)) return
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"))
        LogBuffer(file = file, clock = noon)
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
        val fresh = createTempDirectory().resolve("server.log")
        LogBuffer(file = fresh, clock = noon).add("new")
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(fresh)))
    }

    @Test
    fun `clearing forgets every line, also after a restart, and numbering goes on`() {
        val file = createTempDirectory().resolve("server.log")
        val logs = LogBuffer(file = file, clock = noon)
        repeat(3) { logs.add("old $it") }
        logs.clear()
        logs.add("new")
        assertEquals(listOf("new"), logs.after(2).map { it.text })
        assertEquals(listOf("new"), LogBuffer(file = file, clock = noon).after(-1).map { it.text })
    }
}
