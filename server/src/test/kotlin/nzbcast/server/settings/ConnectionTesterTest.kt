package nzbcast.server.settings

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.basicAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import nzbcast.server.Access
import nzbcast.server.Settings
import nzbcast.server.module
import nzbcast.server.sources.NewznabClient
import nzbcast.shared.IndexerStatus
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ConnectionTesterTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `tmdb check distinguishes verified, rejected, and unreachable tokens`() = runBlocking {
        val secret = "tmdb-secret-999"
        val okClient = HttpClient(
            MockEngine { request ->
                assertEquals(
                    expected = "Bearer $secret",
                    actual = request.headers[HttpHeaders.Authorization],
                )
                respond(
                    content = """{"success":true}""",
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        val okResult = handleTmdbTest(
            request = TmdbTestRequest(token = secret),
            saved = emptyMap(),
            http = okClient,
        ).second
        assertTrue(okResult.ok)

        val rejectedClient = HttpClient(
            MockEngine {
                respondError(
                    status = HttpStatusCode.Unauthorized,
                    content = """{"status_message":"Invalid API key: $secret"}""",
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        val rejected = handleTmdbTest(
            request = TmdbTestRequest(useSaved = true),
            saved = mapOf(KEY_TMDB_READ_TOKEN to secret),
            http = rejectedClient,
        ).second
        assertFalse(rejected.ok)
        assertTrue("401" in rejected.message)
        assertFalse(secret in rejected.message)

        val downClient = HttpClient(
            MockEngine { throw IOException("Connection refused for $secret") },
        ) { expectSuccess = true }
        val down = handleTmdbTest(
            request = TmdbTestRequest(token = secret),
            saved = emptyMap(),
            http = downClient,
        ).second
        assertFalse(down.ok)
        assertTrue("unreachable" in down.message.lowercase())
        assertFalse(secret in down.message)

        val hugeBodyClient = HttpClient(
            MockEngine {
                respondError(
                    status = HttpStatusCode.BadGateway,
                    content = "$secret " + "x".repeat(2_000),
                )
            },
        ) { expectSuccess = false }
        val bounded = handleTmdbTest(
            request = TmdbTestRequest(token = secret),
            saved = emptyMap(),
            http = hugeBodyClient,
        ).second
        assertFalse(bounded.ok)
        val detail = assertNotNull(bounded.detail)
        assertTrue(detail.length <= MAX_TEST_DETAIL_LENGTH)
        assertFalse(secret in detail)
    }

    @Test
    fun `omdb check handles true, false on 200 or 401, and secret stripping`() = runBlocking {
        val secret = "omdb-secret-777"
        val okClient = HttpClient(
            MockEngine { request ->
                assertEquals(
                    expected = secret,
                    actual = request.url.parameters["apikey"],
                )
                respond(
                    content = """{"Title":"The Shawshank Redemption","Response":"True"}""",
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        val okResult = handleOmdbTest(
            request = OmdbTestRequest(apiKey = secret),
            saved = emptyMap(),
            http = okClient,
        ).second
        assertTrue(okResult.ok)

        val unauthorizedClient = HttpClient(
            MockEngine {
                respondError(
                    status = HttpStatusCode.Unauthorized,
                    content = """{"Response":"False","Error":"Invalid API key $secret!"}""",
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        val failed = handleOmdbTest(
            request = OmdbTestRequest(useSaved = true),
            saved = mapOf(KEY_OMDB_API_KEY to secret),
            http = unauthorizedClient,
        ).second
        assertFalse(failed.ok)
        assertTrue("Invalid API key" in failed.message)
        assertFalse(secret in failed.message)
    }

    @Test
    fun `stalled response body after 200 headers times out cleanly and propagates parent cancel`(): Unit = runBlocking {
        val stalledOmdbChannel = ByteChannel(autoFlush = true)
        val stalledOmdbClient = HttpClient(
            MockEngine {
                respond(
                    content = stalledOmdbChannel,
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        try {
            val result = handleOmdbTest(
                request = OmdbTestRequest(apiKey = "omdb-secret"),
                saved = emptyMap(),
                http = stalledOmdbClient,
                timeout = 50.milliseconds,
            ).second
            assertFalse(result.ok)
            assertTrue("timed out" in result.message.lowercase())
        } finally {
            stalledOmdbChannel.close()
        }

        val stalledTmdbChannel = ByteChannel(autoFlush = true)
        val stalledTmdbClient = HttpClient(
            MockEngine {
                respond(
                    content = stalledTmdbChannel,
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        try {
            val result = handleTmdbTest(
                request = TmdbTestRequest(token = "tmdb-secret"),
                saved = emptyMap(),
                http = stalledTmdbClient,
                timeout = 50.milliseconds,
            ).second
            assertFalse(result.ok)
            assertTrue("timed out" in result.message.lowercase())
        } finally {
            stalledTmdbChannel.close()
        }

        val started = CompletableDeferred<Unit>()
        val waitingClient = HttpClient(
            MockEngine {
                started.complete(Unit)
                delay(5_000)
                respond(
                    content = """{"Response":"True"}""",
                    headers = jsonHeaders(),
                )
            },
        ) { expectSuccess = true }
        val job = async {
            handleOmdbTest(
                request = OmdbTestRequest(apiKey = "omdb-secret"),
                saved = emptyMap(),
                http = waitingClient,
                timeout = 5_000.milliseconds,
            )
        }
        started.await()
        job.cancel()
        assertFailsWith<CancellationException> { job.await() }
    }

    @Test
    fun `indexer check verifies working key, strips secrets on failure, and blocks url mismatch`() = runBlocking {
        val secret = "nzb-secret-555"
        val workingClient = HttpClient(
            MockEngine { request ->
                if (request.url.parameters["t"] == "caps") {
                    respond(content = """<caps><server title="Geek"/></caps>""")
                } else {
                    assertEquals(
                        expected = secret,
                        actual = request.url.parameters["apikey"],
                    )
                    respond(content = """<rss><channel></channel></rss>""")
                }
            },
        ) { expectSuccess = true }
        val saved = mapOf(
            "NEWZNAB_URL" to "https://geek.example/api",
            "NEWZNAB_API_KEY" to secret,
            "NEWZNAB_2_URL" to "https://slug.example/api",
            "NEWZNAB_2_API_KEY" to "slot2-secret",
        )
        val working = handleIndexerTest(
            request = IndexerTestRequest(
                url = "https://geek.example/api",
                savedSlot = 1,
            ),
            saved = saved,
            http = workingClient,
        ).second
        assertTrue(working.ok)
        assertEquals(
            expected = "Geek",
            actual = working.detail,
        )
        assertTrue("Geek" in working.message)

        val mismatch = handleIndexerTest(
            request = IndexerTestRequest(
                url = "https://attacker.example/api",
                savedSlot = 2,
            ),
            saved = saved,
            http = workingClient,
        ).second
        assertFalse(mismatch.ok)
        assertTrue("API key" in mismatch.message)

        val errorClient = HttpClient(
            MockEngine { request ->
                if (request.url.parameters["t"] == "caps") {
                    respond(content = """<caps><server title="Geek"/></caps>""")
                } else {
                    respondError(
                        status = HttpStatusCode.InternalServerError,
                        content = "Failed for $secret",
                    )
                }
            },
        ) { expectSuccess = true }
        val failed = handleIndexerTest(
            request = IndexerTestRequest(
                url = "https://geek.example/api",
                apiKey = secret,
            ),
            saved = emptyMap(),
            http = errorClient,
        ).second
        assertFalse(failed.ok)
        assertFalse(secret in failed.message)
        assertFalse(secret in failed.detail.orEmpty())
    }

    @Test
    fun `newznab timeout fails locally while parent cancellation still propagates`(): Unit = runBlocking {
        val slowClient = HttpClient(
            MockEngine {
                delay(500)
                respond(content = """<caps><server title="Slow"/></caps>""")
            },
        ) { expectSuccess = true }
        val client = NewznabClient(
            http = slowClient,
            baseUrl = "https://slow.example/api",
            apiKey = "secret",
            timeout = 50.milliseconds,
        )
        val status = client.status()
        assertTrue(status is IndexerStatus.Failed)
        assertTrue("timed out" in status.reason.lowercase())

        val started = CompletableDeferred<Unit>()
        val waitingClient = HttpClient(
            MockEngine {
                started.complete(Unit)
                delay(5_000)
                respond(content = """<rss><channel></channel></rss>""")
            },
        ) { expectSuccess = true }
        val job = async {
            NewznabClient(
                http = waitingClient,
                baseUrl = "https://slow.example/api",
                apiKey = "secret",
                timeout = 5_000.milliseconds,
            ).text("movie")
        }
        started.await()
        job.cancel()
        assertFailsWith<CancellationException> { job.await() }
    }

    @Test
    fun `socket nntp probe supports 200 auth success, 481 redaction, 381 missing password, and 281 no-pass`() =
        runBlocking {
            val probe = SocketNntpProbe(
                ioDispatcher = Dispatchers.IO,
                timeout = 2.seconds,
            )

            withNntpServer { reader, writer ->
                writer.send("200 News ready")
                assertEquals(
                    expected = "AUTHINFO USER alice",
                    actual = reader.readLine(),
                )
                writer.send("381 Password required")
                assertEquals(
                    expected = "AUTHINFO PASS secret-password",
                    actual = reader.readLine(),
                )
                writer.send("281 Authentication accepted")
                assertEquals(
                    expected = "QUIT",
                    actual = reader.readLine(),
                )
                writer.send("205 Closing")
            }.use { server ->
                val result = probe.test(
                    host = "127.0.0.1",
                    port = server.localPort,
                    tls = false,
                    username = "alice",
                    password = "secret-password",
                )
                assertTrue(result.ok)
                assertTrue("authenticated" in result.message.lowercase())
            }

            withNntpServer { reader, writer ->
                writer.send("200 News ready")
                assertEquals(
                    expected = "AUTHINFO USER alice",
                    actual = reader.readLine(),
                )
                writer.send("381 Password required")
                assertEquals(
                    expected = "AUTHINFO PASS wrong-password",
                    actual = reader.readLine(),
                )
                writer.send("481 Bad password wrong-password")
                reader.readLine()
            }.use { server ->
                val result = probe.test(
                    host = "127.0.0.1",
                    port = server.localPort,
                    tls = false,
                    username = "alice",
                    password = "wrong-password",
                )
                assertFalse(result.ok)
                assertFalse("wrong-password" in result.message)
                assertTrue(REDACTED_SECRET_MASK in result.message)
            }

            withNntpServer { reader, writer ->
                writer.send("201 No posting")
                assertEquals(
                    expected = "AUTHINFO USER alice",
                    actual = reader.readLine(),
                )
                writer.send("381 Password required")
                reader.readLine()
            }.use { server ->
                val result = probe.test(
                    host = "127.0.0.1",
                    port = server.localPort,
                    tls = false,
                    username = "alice",
                    password = null,
                )
                assertFalse(result.ok)
                assertTrue("password" in result.message.lowercase())
            }

            withNntpServer { reader, writer ->
                writer.send("200 News ready")
                assertEquals(
                    expected = "AUTHINFO USER tokenuser",
                    actual = reader.readLine(),
                )
                writer.send("281 Ok")
                assertEquals(
                    expected = "QUIT",
                    actual = reader.readLine(),
                )
            }.use { server ->
                val result = probe.test(
                    host = "127.0.0.1",
                    port = server.localPort,
                    tls = false,
                    username = "tokenuser",
                    password = null,
                )
                assertTrue(result.ok)
            }
        }

    @Test
    fun `socket nntp probe times out on silent server and rejects crlf injection`() = runBlocking {
        val probe = SocketNntpProbe(
            ioDispatcher = Dispatchers.IO,
            timeout = 150.milliseconds,
        )
        val release = CompletableDeferred<Unit>()
        ServerSocket(0).use { server ->
            val acceptThread = thread(isDaemon = true) {
                try {
                    server.accept().use {
                        runBlocking { release.await() }
                    }
                } catch (_: Exception) {
                }
            }
            val timedOut = probe.test(
                host = "127.0.0.1",
                port = server.localPort,
                tls = false,
                username = "alice",
                password = "password",
            )
            release.complete(Unit)
            acceptThread.join(1_000)
            assertFalse(timedOut.ok)
            assertTrue("timed out" in timedOut.message.lowercase())
        }

        val injected = probe.test(
            host = "127.0.0.1",
            port = DEFAULT_USENET_PORT,
            tls = false,
            username = "alice\r\nQUIT",
            password = "password",
        )
        assertFalse(injected.ok)
        assertTrue("line break" in injected.message.lowercase())
    }

    @Test
    fun `usenet tester enforces host match for saved passwords`() = runBlocking {
        var capturedPassword: String? = "unset"
        val probe = NntpProbe { _, _, _, _, password ->
            capturedPassword = password
            TestResult.passed(message = "Connected (TLS) and authenticated.")
        }
        val saved = mapOf(
            KEY_USENET_HOST to "news.example.com",
            KEY_USENET_PASS to "primary-secret",
            "USENET_BLOCK_1_HOST" to "block.example.com",
            "USENET_BLOCK_1_PASS" to "block-secret",
        )

        handleUsenetTest(
            request = UsenetTestRequest(
                host = "news.example.com",
                username = "user",
                savedKind = UsenetTestRequest.SAVED_KIND_PRIMARY,
            ),
            saved = saved,
            nntpProbe = probe,
        )
        assertEquals(
            expected = "primary-secret",
            actual = capturedPassword,
        )

        handleUsenetTest(
            request = UsenetTestRequest(
                host = "evil.example.com",
                username = "user",
                savedKind = UsenetTestRequest.SAVED_KIND_PRIMARY,
            ),
            saved = saved,
            nntpProbe = probe,
        )
        assertNull(capturedPassword)

        handleUsenetTest(
            request = UsenetTestRequest(
                host = "block.example.com",
                username = "user",
                savedKind = UsenetTestRequest.SAVED_KIND_BLOCK,
                savedSlot = 1,
            ),
            saved = saved,
            nntpProbe = probe,
        )
        assertEquals(
            expected = "block-secret",
            actual = capturedPassword,
        )

        val sealedPrimary = json.decodeFromString<UsenetTestRequest>(
            """{"host":"news.example.com","savedAccount":{"type":"primary"}}""",
        )
        handleUsenetTest(
            request = sealedPrimary,
            saved = saved,
            nntpProbe = probe,
        )
        assertEquals(
            expected = "primary-secret",
            actual = capturedPassword,
        )

        val sealedBlock = json.decodeFromString<UsenetTestRequest>(
            """{"host":"block.example.com","savedAccount":{"type":"block","slot":1}}""",
        )
        handleUsenetTest(
            request = sealedBlock,
            saved = saved,
            nntpProbe = probe,
        )
        assertEquals(
            expected = "block-secret",
            actual = capturedPassword,
        )
    }

    @Test
    fun `settings test routes enforce auth, same-origin, validation, and return json test results`() = testApplication {
        val config = createTempDirectory()
        config.resolve("nzbcast").createDirectories().resolve("server.env").writeText(
            "NZBCAST_PASSWORD=hunter2\nTMDB_READ_TOKEN=saved-tmdb\n",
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
                                if (request.url.host == "api.themoviedb.org") {
                                    respondError(HttpStatusCode.Unauthorized)
                                } else {
                                    respond(
                                        content = """{"Response":"True"}""",
                                        headers = jsonHeaders(),
                                    )
                                }
                            },
                        ) { expectSuccess = true }
                    }
                    single<NntpProbe> {
                        NntpProbe { host, port, _, _, _ ->
                            TestResult.passed(
                                message = "Connected to $host:$port.",
                                latencyMilliseconds = 12L,
                            )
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

        assertEquals(
            expected = HttpStatusCode.Unauthorized,
            actual = client.post("/settings/test/tmdb") {
                contentType(ContentType.Application.Json)
                setBody("""{"useSaved":true}""")
            }.status,
        )

        val crossOrigin = client.post("/settings/test/tmdb") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
            header(
                key = HttpHeaders.Host,
                value = "localhost:8700",
            )
            header(
                key = HttpHeaders.Origin,
                value = "https://attacker.example",
            )
            contentType(ContentType.Application.Json)
            setBody("""{"useSaved":true}""")
        }
        assertEquals(
            expected = HttpStatusCode.Forbidden,
            actual = crossOrigin.status,
        )

        val malformed = client.post("/settings/test/omdb") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
            header(
                key = HttpHeaders.Host,
                value = "localhost:8700",
            )
            header(
                key = HttpHeaders.Origin,
                value = "http://localhost:8700",
            )
            contentType(ContentType.Application.Json)
            setBody("""{bad""")
        }
        assertEquals(
            expected = HttpStatusCode.BadRequest,
            actual = malformed.status,
        )
        assertFalse(json.decodeFromString<TestResult>(malformed.bodyAsText()).ok)

        val missingKey = client.post("/settings/test/indexer") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
            contentType(ContentType.Application.Json)
            setBody("""{"url":"https://indexer.example/api"}""")
        }
        assertEquals(
            expected = HttpStatusCode.BadRequest,
            actual = missingKey.status,
        )

        val rejectedUpstream = client.post("/settings/test/tmdb") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
            header(
                key = HttpHeaders.Host,
                value = "localhost:8700",
            )
            header(
                key = HttpHeaders.Origin,
                value = "http://localhost:8700",
            )
            contentType(ContentType.Application.Json)
            setBody("""{"useSaved":true}""")
        }
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = rejectedUpstream.status,
        )
        val tmdbResult = json.decodeFromString<TestResult>(rejectedUpstream.bodyAsText())
        assertFalse(tmdbResult.ok)
        assertTrue("401" in tmdbResult.message)

        val usenetOk = client.post("/settings/test/usenet") {
            basicAuth(
                username = "me",
                password = "hunter2",
            )
            contentType(ContentType.Application.Json)
            setBody("""{"host":"news.example.com","port":563,"tls":true,"savedAccount":{"type":"primary"}}""")
        }
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = usenetOk.status,
        )
        val usenetBody = usenetOk.bodyAsText()
        assertTrue("\"latencyMs\":12" in usenetBody)
        assertTrue(json.decodeFromString<TestResult>(usenetBody).ok)
    }

    private fun jsonHeaders() = headersOf(
        name = HttpHeaders.ContentType,
        value = ContentType.Application.Json.toString(),
    )

    private fun withNntpServer(handler: (BufferedReader, OutputStreamWriter) -> Unit): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            try {
                server.accept().use { client ->
                    val reader = BufferedReader(
                        InputStreamReader(
                            client.getInputStream(),
                            Charsets.UTF_8,
                        ),
                    )
                    val writer = OutputStreamWriter(
                        client.getOutputStream(),
                        Charsets.UTF_8,
                    )
                    handler(
                        reader,
                        writer,
                    )
                }
            } catch (_: Exception) {
            }
        }
        return server
    }

    private fun OutputStreamWriter.send(line: String) {
        write("$line\r\n")
        flush()
    }
}
