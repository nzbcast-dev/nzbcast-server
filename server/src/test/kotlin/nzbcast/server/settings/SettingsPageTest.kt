package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.basicAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.parameters
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import nzbcast.server.Access
import nzbcast.server.Settings
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.LibraryDatabase
import nzbcast.server.library.UnavailableStore
import nzbcast.server.module
import nzbcast.shared.PlayTarget
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsPageTest {
    @Test
    fun `the page says a key or password is set without showing any of it`() = testSettingsApplication(
        environmentContent = "NZBCAST_PASSWORD=hunter2\nTMDB_READ_TOKEN=token-wxyz\nUSENET_PASS=pass-qrst\n",
    ) { _ ->
        val page = client.get("/settings") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
        }.bodyAsText()
        assertTrue("Set. Leave blank to keep it." in page)
        listOf("hunter2", "wxyz", "qrst").forEach { secret ->
            assertFalse(
                actual = secret in page,
                message = secret,
            )
        }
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
            form = formParameters(
                listOf(
                    "NEWZNAB_URL" to "https://indexer.example/api",
                    "NEWZNAB_API_KEY" to "",
                    "USENET_HOST" to "news.example.com",
                    "USENET_PASS" to "",
                ),
            ),
            saved = saved,
        )
        assertEquals(
            expected = saved,
            actual = unchanged,
        )

        val moved = changedSettings(
            form = formParameters(
                listOf(
                    "NEWZNAB_URL" to "https://attacker.example/api",
                    "USENET_HOST" to "news.attacker.example",
                    "USENET_PASS" to "",
                    "USENET_BLOCK_1_HOST" to "block.attacker.example",
                ),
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
            form = formParameters(
                listOf(
                    "NEWZNAB_URL" to "https://other.example/api",
                    "NEWZNAB_API_KEY" to "new-key",
                ),
            ),
            saved = mapOf(
                "NEWZNAB_URL" to "https://indexer.example/api",
                "NEWZNAB_API_KEY" to "key",
            ),
        )
        assertEquals(
            expected = "new-key",
            actual = values["NEWZNAB_API_KEY"],
        )
    }

    @Test
    fun `a failed indexer check hides the API key on the settings page`() = testSettingsApplication(
        environmentContent = "NZBCAST_PASSWORD=hunter2\n" +
            "NEWZNAB_URL=https://indexer.example/api\n" +
            "NEWZNAB_API_KEY=secret-indexer-key\n",
        httpClient = HttpClient(
            MockEngine { request ->
                if (request.url.parameters["t"] == "caps") {
                    respond("""<caps><server title="Geek"/></caps>""")
                } else {
                    respondError(HttpStatusCode.InternalServerError)
                }
            },
        ) {
            expectSuccess = true
        },
    ) { _ ->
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

    @Test
    fun `GET settings renders all 4 section tabs, indexers, block servers, clear toggles, and test buttons`() =
        testSettingsApplication(
            environmentContent = """
                NZBCAST_PASSWORD=hunter2
                TMDB_READ_TOKEN=tmdb-secret-111
                OMDB_API_KEY=omdb-secret-222
                NZBCAST_LANGUAGE=en
                NEWZNAB_NAME=MainGeek
                NEWZNAB_URL=https://one.example/api
                NEWZNAB_API_KEY=idx-secret-333
                NEWZNAB_TIMEOUT=25
                NEWZNAB_2_NAME=BackupSlug
                NEWZNAB_2_URL=https://two.example/api
                NEWZNAB_2_API_KEY=idx-secret-444
                NEWZNAB_2_ENABLED=false
                USENET_HOST=news.example.com
                USENET_PORT=119
                USENET_TLS=false
                USENET_PASS=usenet-secret-555
                USENET_BLOCK_1_HOST=block1.example.com
                USENET_BLOCK_1_PASS=block1-secret-666
                USENET_BLOCK_2_HOST=block2.example.com
                USENET_BLOCK_2_PASS=block2-secret-777
            """.trimIndent() + "\n",
            httpClient = HttpClient(
                MockEngine {
                    respond("""<caps><server title="Geek"/></caps>""")
                },
            ),
        ) { _ ->
            val page = client.get("/settings") {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
            }.bodyAsText()

            listOf(
                "Metadata &amp; Playback",
                "Indexers",
                "Usenet Servers",
                "Access &amp; Network",
                "MainGeek",
                "BackupSlug",
                "https://one.example/api",
                "https://two.example/api",
                "block1.example.com",
                "block2.example.com",
                "CLEAR_OMDB_API_KEY",
                "CLEAR_NEWZNAB_API_KEY",
                "CLEAR_NEWZNAB_2_API_KEY",
                "CLEAR_USENET_PASS",
                "CLEAR_USENET_BLOCK_1_PASS",
                "CLEAR_USENET_BLOCK_2_PASS",
                "/settings/test/tmdb",
                "/settings/test/omdb",
                "/settings/test/indexer",
                "/settings/test/usenet",
                "/logs",
                "data-health-check=\"/health\"",
                "NZBCAST_MAX_QUALITY",
                "NZBCAST_REGION",
                "NZBCAST_TRENDING_SOURCES",
                "NZBCAST_PREWARM_NEXT_EPISODE",
                "data-reset-failed=\"/settings/reset-failed\"",
            ).forEach { expected ->
                assertTrue(
                    actual = expected in page,
                    message = "Expected '$expected' in settings page",
                )
            }
            assertFalse(
                actual = "href=\"/health\"" in page,
                message = "Health should be an inline check button rather than a direct page link",
            )

            listOf(
                "hunter2",
                "tmdb-secret-111",
                "omdb-secret-222",
                "idx-secret-333",
                "idx-secret-444",
                "usenet-secret-555",
                "block1-secret-666",
                "block2-secret-777",
            ).forEach { secret ->
                assertFalse(
                    actual = secret in page,
                    message = "Secret '$secret' leaked in HTML",
                )
            }
        }

    @Test
    fun `POST settings with invalid fields returns 400, preserves non-secret edits, and does not save or restart`() {
        val initialEnvironment = """
            NZBCAST_PASSWORD=hunter2
            TMDB_READ_TOKEN=saved-tmdb-secret
            NEWZNAB_URL=https://one.example/api
            NEWZNAB_API_KEY=saved-idx-secret
            USENET_HOST=news.example.com
        """.trimIndent() + "\n"
        var restarted = false

        testSettingsApplication(
            environmentContent = initialEnvironment,
            restart = { restarted = true },
        ) { environmentFile ->
            val response = client.submitForm(
                url = "/settings",
                formParameters = formParameters(
                    listOf(
                        "INDEXERS_MANAGED" to "1",
                        "BLOCKS_MANAGED" to "1",
                        "TMDB_READ_TOKEN" to "",
                        "NEWZNAB_SOURCE_SLOT" to "1",
                        "NEWZNAB_NAME" to "PrimaryEdited",
                        "NEWZNAB_URL" to "ftp://bad.example/api",
                        "NEWZNAB_API_KEY" to "",
                        "NEWZNAB_ENABLED" to "false",
                        "NEWZNAB_ENABLED" to "true",
                        "NEWZNAB_TIMEOUT" to "999",
                        "NEWZNAB_2_SOURCE_SLOT" to "",
                        "NEWZNAB_2_NAME" to "SecondRow",
                        "NEWZNAB_2_URL" to "https://valid2.example/api",
                        "NEWZNAB_2_API_KEY" to "typed-secret-never-echo",
                        "NEWZNAB_2_ENABLED" to "false",
                        "NEWZNAB_2_ENABLED" to "true",
                        "NEWZNAB_2_TIMEOUT" to "20",
                        "USENET_HOST" to "news.example.com:563",
                        "USENET_PORT" to "70000",
                        "USENET_TLS" to "false",
                        "USENET_TLS" to "true",
                        "USENET_CONNECTIONS" to "20",
                        "USENET_BLOCK_1_SOURCE_SLOT" to "",
                        "USENET_BLOCK_1_HOST" to "block.example.com",
                        "USENET_BLOCK_1_CONNECTIONS" to "0",
                        "NZBCAST_PASSWORD" to "new-pw-never-echo",
                        "NZBCAST_PASSWORD_CONFIRM" to "mismatch",
                    ),
                ),
            ) {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
                header(
                    key = HttpHeaders.Host,
                    value = "localhost",
                )
                header(
                    key = HttpHeaders.Origin,
                    value = "http://localhost",
                )
            }

            assertEquals(
                expected = HttpStatusCode.BadRequest,
                actual = response.status,
            )
            assertFalse(restarted)
            assertEquals(
                expected = initialEnvironment,
                actual = environmentFile.readText(),
            )

            val body = response.bodyAsText()
            assertTrue("data-initial-tab=\"indexers\"" in body)
            assertTrue("PrimaryEdited" in body)
            assertTrue("ftp://bad.example/api" in body)
            assertTrue("SecondRow" in body)
            assertTrue("https://valid2.example/api" in body)
            assertTrue("news.example.com:563" in body)
            assertTrue("70000" in body)
            assertTrue("block.example.com" in body)
            assertTrue("Enter a valid http:// or https:// URL." in body)
            assertTrue("Timeout must be between 3 and 120 seconds." in body)
            assertTrue("Enter a valid hostname or IP without a port or scheme." in body)
            assertTrue("Port must be a whole number from 1 to 65535." in body)
            assertTrue("Passwords do not match." in body)

            listOf(
                "saved-tmdb-secret",
                "saved-idx-secret",
                "typed-secret-never-echo",
                "new-pw-never-echo",
            ).forEach { secret ->
                assertFalse(
                    actual = secret in body,
                    message = "Secret '$secret' leaked in 400 page",
                )
            }
        }
    }

    @Test
    fun `POST settings with valid reordered indexers and block updates saves server env and restarts`() {
        var restarted = false
        testSettingsApplication(
            environmentContent = """
                NZBCAST_PASSWORD=hunter2
                TMDB_READ_TOKEN=saved-tmdb
                OMDB_API_KEY=saved-omdb
                NEWZNAB_URL=https://one.example/api
                NEWZNAB_API_KEY=key-one
                NEWZNAB_2_URL=https://two.example/api
                NEWZNAB_2_API_KEY=key-two
                USENET_HOST=news.example.com
                USENET_PASS=usenet-pass
                USENET_BLOCK_1_HOST=block1.example.com
                USENET_BLOCK_1_PASS=block1-pass
                USENET_BLOCK_2_HOST=block2.example.com
                USENET_BLOCK_2_PASS=block2-pass
            """.trimIndent() + "\n",
            restart = { restarted = true },
        ) { environmentFile ->
            val response = client.submitForm(
                url = "/settings",
                formParameters = formParameters(
                    listOf(
                        "INDEXERS_MANAGED" to "1",
                        "BLOCKS_MANAGED" to "1",
                        "TMDB_READ_TOKEN" to "",
                        "OMDB_API_KEY" to "",
                        "CLEAR_OMDB_API_KEY" to "true",
                        "NZBCAST_LANGUAGE" to "en",
                        "NZBCAST_SUBTITLE_LANGUAGE" to "",
                        "NZBCAST_SUBTITLES" to "",
                        "NZBCAST_MAX_QUALITY" to "2160p",
                        "NZBCAST_REGION" to "GB",
                        "NZBCAST_TRENDING_SOURCES" to "",
                        "NZBCAST_TRENDING_SOURCES" to "hulu",
                        "NZBCAST_TRENDING_SOURCES" to "netflix",
                        "NZBCAST_PREWARM_NEXT_EPISODE" to "false",
                        // Move old slot 2 to slot 1 (keeping its key), replace slot 2 with a brand new indexer
                        "NEWZNAB_SOURCE_SLOT" to "2",
                        "NEWZNAB_NAME" to "PromotedTwo",
                        "NEWZNAB_URL" to "https://two.example/api",
                        "NEWZNAB_API_KEY" to "",
                        "NEWZNAB_ENABLED" to "false",
                        "NEWZNAB_ENABLED" to "true",
                        "NEWZNAB_TIMEOUT" to "30",
                        "NEWZNAB_2_SOURCE_SLOT" to "",
                        "NEWZNAB_2_NAME" to "BrandNew",
                        "NEWZNAB_2_URL" to "https://three.example/api",
                        "NEWZNAB_2_API_KEY" to "key-three",
                        "NEWZNAB_2_ENABLED" to "false",
                        "NEWZNAB_2_ENABLED" to "true",
                        "NEWZNAB_2_TIMEOUT" to "15",
                        "USENET_HOST" to "news.example.com",
                        "USENET_PORT" to "563",
                        "USENET_TLS" to "false",
                        "USENET_TLS" to "true",
                        "USENET_USER" to "",
                        "USENET_PASS" to "",
                        "USENET_CONNECTIONS" to "20",
                        // Keep old block 2 as slot 1, clear its password, switch to port 119 plain
                        "USENET_BLOCK_1_SOURCE_SLOT" to "2",
                        "USENET_BLOCK_1_HOST" to "block2.example.com",
                        "USENET_BLOCK_1_PORT" to "119",
                        "USENET_BLOCK_1_TLS" to "false",
                        "USENET_BLOCK_1_USER" to "blkuser",
                        "USENET_BLOCK_1_PASS" to "",
                        "CLEAR_USENET_BLOCK_1_PASS" to "true",
                        "USENET_BLOCK_1_CONNECTIONS" to "8",
                        "USENET_BLOCK_1_ENABLED" to "false",
                        "USENET_BLOCK_1_ENABLED" to "true",
                        "NZBCAST_PASSWORD" to "",
                        "NZBCAST_PASSWORD_CONFIRM" to "",
                        "NZBCAST_HOSTNAMES" to "box.local",
                    ),
                ),
            ) {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
                header(
                    key = HttpHeaders.Host,
                    value = "localhost",
                )
                header(
                    key = HttpHeaders.Origin,
                    value = "http://localhost",
                )
            }

            assertEquals(
                expected = HttpStatusCode.Found,
                actual = response.status,
            )
            assertEquals(
                expected = "/settings?saved=1",
                actual = response.headers[HttpHeaders.Location],
            )
            assertTrue(restarted)

            val persisted = readEnvironment(environmentFile)
            assertNull(persisted["OMDB_API_KEY"])
            assertEquals(
                expected = "PromotedTwo",
                actual = persisted["NEWZNAB_NAME"],
            )
            assertEquals(
                expected = "https://two.example/api",
                actual = persisted["NEWZNAB_URL"],
            )
            assertEquals(
                expected = "key-two",
                actual = persisted["NEWZNAB_API_KEY"],
            )
            assertEquals(
                expected = "30",
                actual = persisted["NEWZNAB_TIMEOUT"],
            )
            assertEquals(
                expected = "BrandNew",
                actual = persisted["NEWZNAB_2_NAME"],
            )
            assertEquals(
                expected = "https://three.example/api",
                actual = persisted["NEWZNAB_2_URL"],
            )
            assertEquals(
                expected = "key-three",
                actual = persisted["NEWZNAB_2_API_KEY"],
            )
            assertEquals(
                expected = "block2.example.com",
                actual = persisted["USENET_BLOCK_1_HOST"],
            )
            assertEquals(
                expected = "119",
                actual = persisted["USENET_BLOCK_1_PORT"],
            )
            assertEquals(
                expected = "false",
                actual = persisted["USENET_BLOCK_1_TLS"],
            )
            assertNull(persisted["USENET_BLOCK_1_PASS"])
            assertNull(persisted["USENET_BLOCK_2_HOST"])
            assertNull(persisted["USENET_BLOCK_2_PASS"])
            assertEquals(
                expected = "box.local",
                actual = persisted["NZBCAST_HOSTNAMES"],
            )
            assertEquals(
                expected = "2160p",
                actual = persisted["NZBCAST_MAX_QUALITY"],
            )
            assertEquals(
                expected = "GB",
                actual = persisted["NZBCAST_REGION"],
            )
            assertEquals(
                expected = "netflix,hulu",
                actual = persisted["NZBCAST_TRENDING_SOURCES"],
            )
            assertEquals(
                expected = "false",
                actual = persisted["NZBCAST_PREWARM_NEXT_EPISODE"],
            )

            val savedPage = client.get("/settings?saved=1") {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
            }.bodyAsText()
            assertTrue("Saved. The server is restarting" in savedPage)
        }
    }

    @Test
    fun `POST settings rejects cross-origin requests with 403`() {
        val initialEnvironment = "NZBCAST_PASSWORD=hunter2\nTMDB_READ_TOKEN=saved-tmdb\n"
        var restarted = false
        testSettingsApplication(
            environmentContent = initialEnvironment,
            restart = { restarted = true },
        ) { environmentFile ->
            val response = client.submitForm(
                url = "/settings",
                formParameters = formParameters(
                    listOf("TMDB_READ_TOKEN" to "x"),
                ),
            ) {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
                header(
                    key = HttpHeaders.Host,
                    value = "localhost",
                )
                header(
                    key = HttpHeaders.Origin,
                    value = "http://attacker.example",
                )
            }
            assertEquals(
                expected = HttpStatusCode.Forbidden,
                actual = response.status,
            )
            assertFalse(restarted)
            assertEquals(
                expected = initialEnvironment,
                actual = environmentFile.readText(),
            )
        }
    }

    @Test
    fun `GET settings skips probing the primary indexer when NEWZNAB_ENABLED is false`() {
        var requests = 0
        testSettingsApplication(
            environmentContent = """
                NZBCAST_PASSWORD=hunter2
                NEWZNAB_URL=https://disabled.example/api
                NEWZNAB_API_KEY=disabled-secret
                NEWZNAB_ENABLED=false
            """.trimIndent() + "\n",
            httpClient = HttpClient(
                MockEngine {
                    requests += 1
                    respondError(HttpStatusCode.InternalServerError)
                },
            ),
        ) { _ ->
            val response = client.get("/settings") {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
            }
            assertEquals(
                expected = HttpStatusCode.OK,
                actual = response.status,
            )
            assertEquals(
                expected = 0,
                actual = requests,
            )
            val page = response.bodyAsText()
            assertFalse("Indexer check failed:" in page)
            assertFalse("Connected to" in page)
            assertFalse("disabled-secret" in page)
        }
    }

    @Test
    fun `POST settings reset-failed requires auth and same-origin and clears failure stores`() {
        val database = LibraryDatabase.open(createTempDirectory().resolve("library.db"))
        val failed = FailedReleaseStore(database)
        val unavailable = UnavailableStore(database)

        testSettingsApplication(
            environmentContent = "NZBCAST_PASSWORD=hunter2\n",
            failedReleases = failed,
            unavailable = unavailable,
        ) { _ ->
            failed.markFailed("dead-guid")
            unavailable.mark(PlayTarget.Movie(tmdbId = 12))

            val initialPage = client.get("/settings") {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
            }.bodyAsText()
            assertTrue("1 failed release, 1 unavailable title" in initialPage)

            val unauthenticated = client.post("/settings/reset-failed") {
                header(
                    key = HttpHeaders.Host,
                    value = "localhost",
                )
                header(
                    key = HttpHeaders.Origin,
                    value = "http://localhost",
                )
            }
            assertEquals(HttpStatusCode.Unauthorized, unauthenticated.status)

            val crossOrigin = client.post("/settings/reset-failed") {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
                header(
                    key = HttpHeaders.Host,
                    value = "localhost",
                )
                header(
                    key = HttpHeaders.Origin,
                    value = "http://attacker.example",
                )
            }
            assertEquals(HttpStatusCode.Forbidden, crossOrigin.status)
            assertEquals(1L, failed.count())
            assertEquals(1L, unavailable.count())

            val cleared = client.post("/settings/reset-failed") {
                basicAuth(
                    username = "me",
                    password = "hunter2",
                )
                header(
                    key = HttpHeaders.Host,
                    value = "localhost",
                )
                header(
                    key = HttpHeaders.Origin,
                    value = "http://localhost",
                )
            }
            assertEquals(HttpStatusCode.OK, cleared.status)
            assertEquals(0L, failed.count())
            assertEquals(0L, unavailable.count())
        }
    }

    private fun testSettingsApplication(
        environmentContent: String,
        httpClient: HttpClient = HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }),
        failedReleases: FailedReleaseStore? = null,
        unavailable: UnavailableStore? = null,
        restart: () -> Unit = {},
        block: suspend ApplicationTestBuilder.(environmentFile: Path) -> Unit,
    ) = testApplication {
        val config = createTempDirectory()
        val environmentFile = config.resolve("nzbcast").createDirectories().resolve("server.env")
        environmentFile.writeText(environmentContent)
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
                    single { httpClient }
                    if (failedReleases != null) single { failedReleases }
                    if (unavailable != null) single { unavailable }
                },
                settings = settings,
                access = Access(
                    password = settings.password,
                    secret = ByteArray(32),
                ),
                restart = restart,
            )
        }
        block(environmentFile)
    }

    private fun formParameters(entries: List<Pair<String, String>>): Parameters = parameters {
        entries.forEach { (name, value) ->
            append(
                name = name,
                value = value,
            )
        }
    }
}
