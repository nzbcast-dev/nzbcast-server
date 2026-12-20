package nzbcast.server.settings

import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class EnvironmentFileTest {
    @Test
    fun `rewrite keeps other lines in place and appends new values`() {
        val file = createTempDirectory().resolve("server.env")
        file.writeText("# keys\nTMDB_READ_TOKEN=old\nNZBCAST_DATA_DIR=/data\n")
        val values = readEnvironment(file) + mapOf("TMDB_READ_TOKEN" to "new", "USENET_HOST" to "news.example.com")
        writeEnvironment(
            file = file,
            values = values,
        )
        assertEquals(
            expected = "# keys\nTMDB_READ_TOKEN=new\nNZBCAST_DATA_DIR=/data\nUSENET_HOST=news.example.com\n",
            actual = file.readText(),
        )
    }

    @Test
    fun `removed names leave the file`() {
        val file = createTempDirectory().resolve("server.env")
        file.writeText(
            "USENET_BLOCK_1_HOST=a.example.com\n" +
                "USENET_BLOCK_1_PASS=secret\n" +
                "USENET_BLOCK_2_HOST=b.example.com\n",
        )
        val removed = setOf("USENET_BLOCK_1_HOST", "USENET_BLOCK_1_PASS")
        writeEnvironment(
            file = file,
            values = readEnvironment(file) - removed,
            removed = removed,
        )
        assertEquals(
            expected = "USENET_BLOCK_2_HOST=b.example.com\n",
            actual = file.readText(),
        )
    }
}
