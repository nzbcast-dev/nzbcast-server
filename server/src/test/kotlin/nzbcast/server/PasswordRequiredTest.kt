package nzbcast.server

import io.ktor.client.request.cookie
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.http.setCookie
import io.ktor.server.testing.testApplication
import nzbcast.server.logs.LogBuffer
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class PasswordRequiredTest {
    @Test
    fun `the logs ask for the password once one is set, and health stays open`() = testApplication {
        val settings = Settings.fromEnvironment(mapOf("HOME" to "/nonexistent", "NZBCAST_PASSWORD" to "secret"))
        application {
            module(
                dependencies = org.koin.dsl.module {
                    single { LogBuffer(file = createTempDirectory().resolve("server.log")) }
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
            actual = client.get("/logs.txt").status,
        )
        assertEquals(
            expected = HttpStatusCode.Unauthorized,
            actual = client.get("/logs.txt") { header(HttpHeaders.Authorization, basic("me:guess")) }.status,
        )
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.get("/logs.txt") { header(HttpHeaders.Authorization, basic("me:secret")) }.status,
        )
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.get("/health").status,
        )
    }

    @Test
    fun `a browser signs in on the sign-in page and its cookie opens the logs`() = testApplication {
        val settings = Settings.fromEnvironment(mapOf("HOME" to "/nonexistent", "NZBCAST_PASSWORD" to "secret"))
        application {
            module(
                dependencies = org.koin.dsl.module {
                    single { LogBuffer(file = createTempDirectory().resolve("server.log")) }
                },
                settings = settings,
                access = Access(
                    password = settings.password,
                    secret = ByteArray(32),
                ),
            )
        }
        val browser = createClient { followRedirects = false }
        val opened = browser.get("/logs.txt") { header(HttpHeaders.Accept, "text/html") }
        assertEquals(
            expected = "/signin?then=%2Flogs.txt",
            actual = opened.headers[HttpHeaders.Location],
        )
        assertEquals(
            expected = HttpStatusCode.Unauthorized,
            actual = browser.submitForm(
                url = "/signin",
                formParameters = parameters { append("password", "guess") },
            ).status,
        )
        val signedIn = browser.submitForm(
            url = "/signin",
            formParameters = parameters {
                append("password", "secret")
                append("then", "/logs.txt")
            },
        )
        assertEquals(
            expected = "/logs.txt",
            actual = signedIn.headers[HttpHeaders.Location],
        )
        val cookie = signedIn.setCookie().single { it.name == SESSION_COOKIE }
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = browser.get("/logs.txt") { cookie(name = cookie.name, value = cookie.value) }.status,
        )
        val elsewhere = browser.submitForm(
            url = "/signin",
            formParameters = parameters {
                append("password", "secret")
                append("then", "//evil.example")
            },
        )
        assertEquals(
            expected = "/settings",
            actual = elsewhere.headers[HttpHeaders.Location],
        )
    }

    private fun basic(credentials: String) = "Basic " + Base64.getEncoder().encodeToString(credentials.toByteArray())
}
