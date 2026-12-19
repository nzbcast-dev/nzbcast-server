package nzbcast.server.playback

import io.github.carterhudson.usenet.NntpServer
import kotlin.test.Test
import kotlin.test.assertEquals

class BlockUsageTest {
    @Test
    fun `the line names each block account that supplied articles`() {
        assertEquals(
            expected = "Block accounts supplied 85 articles in the last minute: " +
                "news.blocknews.net 80, eu.example.net 5",
            actual = blockUsageLine(
                blocks = listOf(
                    NntpServer(host = "news.blocknews.net"),
                    NntpServer(host = "idle.example.net"),
                    NntpServer(host = "eu.example.net"),
                ),
                added = listOf(80, 0, 5),
            ),
        )
    }
}
