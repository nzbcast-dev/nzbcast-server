package nzbcast.server

import kotlinx.coroutines.CompletableDeferred
import nzbcast.server.logs.LogBuffer
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class ServerReloadTest {
    @Test
    fun `reload stops cleanly, rebinds the same port, and serves updated settings`() {
        val dir = createTempDirectory()
        val envFile = dir.resolve("server.env")
        envFile.writeText("")
        val port = ServerSocket(0).use { it.localPort }
        val stopping = AtomicBoolean(false)
        val activeReload = AtomicReference<CompletableDeferred<Unit>?>(null)
        val reloaded = CompletableDeferred<Unit>()
        val logs = LogBuffer(dir.resolve("server.log"))
        val env = mapOf(
            "NZBCAST_CONFIG_DIR" to dir.toString(),
            "NZBCAST_DATA_DIR" to dir.toString(),
        )
        val thread = Thread {
            runServerLoop(
                initialSettings = Settings.fromEnvironment(env),
                logs = logs,
                stopping = stopping,
                activeReload = activeReload,
                port = port,
                reloadSettings = {
                    Settings.fromEnvironment(env).also { reloaded.complete(Unit) }
                },
                reloadDelay = 0.milliseconds,
                frontend = {},
            )
        }
        thread.start()

        try {
            assertEquals("unconfigured", awaitGet(port, "/health"))

            envFile.writeText(
                listOf(
                    "TMDB_READ_TOKEN=token",
                    "NEWZNAB_URL=https://indexer.example/api",
                    "NEWZNAB_API_KEY=key",
                    "USENET_HOST=news.example.com",
                ).joinToString("\n"),
            )
            activeReload.get()?.complete(Unit)
            reloaded.getBlocking(timeoutMillis = 10_000)

            assertEquals("ok", awaitGet(port, "/health"))
        } finally {
            stopping.set(true)
            activeReload.get()?.complete(Unit)
            thread.join(10_000)
        }
        assertTrue(!thread.isAlive, "server loop should exit cleanly when stopping is set")
    }

    private fun awaitGet(
        port: Int,
        path: String,
    ): String {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            try {
                val connection = URI("http://127.0.0.1:$port$path").toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = 500
                connection.readTimeout = 500
                return connection.inputStream.bufferedReader().use { it.readText() }
            } catch (error: Exception) {
                if (System.currentTimeMillis() >= deadline) throw error
                Thread.sleep(50)
            }
        }
    }

    private fun CompletableDeferred<Unit>.getBlocking(timeoutMillis: Long) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!isCompleted) {
            if (System.currentTimeMillis() >= deadline) error("Timed out waiting for reload")
            Thread.sleep(25)
        }
    }
}
