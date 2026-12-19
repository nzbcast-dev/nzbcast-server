package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.basicAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.parametersOf
import io.ktor.server.testing.testApplication
import nzbcast.server.Access
import nzbcast.server.Settings
import nzbcast.server.module
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsPageTest {
    @Test
    fun `the page says a key or password is set without showing any of it`() = testApplication {
        val config = createTempDirectory()
        config.resolve("nzbcast").createDirectories().resolve("server.env").writeText(
            "NZBCAST_PASSWORD=hunter2\nTMDB_READ_TOKEN=token-wxyz\nUSENET_PASS=pass-qrst\n",
        )
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "XDG_CONFIG_HOME" to config.toString(),
                "NZBCAST_PASSWORD" to "hunter2",
            ),
        )
        application {
            module(
                dependencies = org.koin.dsl.module {
                    single { HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }) }
                },
                settings = settings,
                access = Access(
                    password = settings.password,
                    secret = ByteArray(32),
                ),
            )
        }
        val page = client.get("/settings") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
        }.bodyAsText()
        assertTrue("Set. Leave blank to keep it." in page)
        listOf("hunter2", "wxyz", "qrst").forEach { assertFalse(it in page, it) }
    }

    @Test
    fun `a saved key or password is dropped when its address changes, not when it stays`() {
        val saved = mapOf(
            "NEWZNAB_URL" to "https://indexer.example/api",
            "NEWZNAB_API_KEY" to "key",
            "USENET_HOST" to "news.example.com",
            "USENET_PASS" to "pass",
            "USENET_BLOCK_1_HOST" to "block.example.com",
            "USENET_BLOCK_1_PASS" to "block-pass",
        )
        val unchanged = changedSettings(
            form = parametersOf(
                "NEWZNAB_URL" to listOf("https://indexer.example/api"),
                "NEWZNAB_API_KEY" to listOf(""),
                "USENET_HOST" to listOf("news.example.com"),
                "USENET_PASS" to listOf(""),
            ),
            saved = saved,
        )
        assertEquals(saved, unchanged)

        val moved = changedSettings(
            form = parametersOf(
                "NEWZNAB_URL" to listOf("https://attacker.example/api"),
                "USENET_HOST" to listOf("news.attacker.example"),
                "USENET_PASS" to listOf(""),
                "USENET_BLOCK_1_HOST" to listOf("block.attacker.example"),
            ),
            saved = saved,
        )
        assertEquals(
            expected = mapOf(
                "NEWZNAB_URL" to "https://attacker.example/api",
                "USENET_HOST" to "news.attacker.example",
                "USENET_BLOCK_1_HOST" to "block.attacker.example",
            ),
            actual = moved,
        )
    }

    @Test
    fun `a new address keeps the key given with it`() {
        val values = changedSettings(
            form = parametersOf(
                "NEWZNAB_URL" to listOf("https://other.example/api"),
                "NEWZNAB_API_KEY" to listOf("new-key"),
            ),
            saved = mapOf(
                "NEWZNAB_URL" to "https://indexer.example/api",
                "NEWZNAB_API_KEY" to "key",
            ),
        )
        assertEquals("new-key", values["NEWZNAB_API_KEY"])
    }

    @Test
    fun `a failed indexer check hides the API key on the settings page`() = testApplication {
        val config = createTempDirectory()
        config.resolve("nzbcast").createDirectories().resolve("server.env").writeText(
            "NZBCAST_PASSWORD=hunter2\n" +
                "NEWZNAB_URL=https://indexer.example/api\n" +
                "NEWZNAB_API_KEY=secret-indexer-key\n",
        )
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "XDG_CONFIG_HOME" to config.toString(),
                "NZBCAST_PASSWORD" to "hunter2",
            ),
        )
        application {
            module(
                dependencies = org.koin.dsl.module {
                    single {
                        HttpClient(
                            MockEngine { request ->
                                if (request.url.parameters["t"] == "caps") {
                                    respond("""<caps><server title="Geek"/></caps>""")
                                } else {
                                    respondError(HttpStatusCode.InternalServerError)
                                }
                            },
                        ) {
                            expectSuccess = true
                        }
                    }
                },
                settings = settings,
                access = Access(
                    password = settings.password,
                    secret = ByteArray(32),
                ),
            )
        }
        val page = client.get("/settings") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
        }.bodyAsText()
        assertTrue("Indexer check failed:" in page)
        assertTrue("apikey=***" in page)
        assertFalse("secret-indexer-key" in page)
    }
}
