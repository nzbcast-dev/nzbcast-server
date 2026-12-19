package nzbcast.server.logs

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogRoutesTest {
    @Test
    fun `GET logs renders HTML viewer for browsers and JSON for API and polling callers`() = testApplication {
        val buffer = LogBuffer(file = createTempDirectory().resolve("server.log"))
        buffer.add("Server started")
        buffer.add("Playing <Episode 1>")

        application {
            install(ContentNegotiation) { json() }
            routing { logRoutes(buffer) }
        }

        val htmlResponse = client.get("/logs") {
            header(
                key = HttpHeaders.Accept,
                value = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            )
        }
        assertEquals(HttpStatusCode.OK, htmlResponse.status)
        assertEquals(ContentType.Text.Html, htmlResponse.contentType()?.withoutParameters())
        val html = htmlResponse.bodyAsText()
        assertTrue("NzbCast logs" in html)
        assertTrue("Server started" in html)
        assertTrue("Playing &lt;Episode 1&gt;" in html)
        assertTrue("href=\"/logs.txt\"" in html)
        assertTrue("href=\"/settings\"" in html)

        val jsonResponse = client.get("/logs") {
            header(
                key = HttpHeaders.Accept,
                value = "application/json",
            )
        }
        assertEquals(HttpStatusCode.OK, jsonResponse.status)
        assertEquals(ContentType.Application.Json, jsonResponse.contentType()?.withoutParameters())
        val json = jsonResponse.bodyAsText()
        assertTrue(""""text":"Server started"""" in json)

        val afterResponse = client.get("/logs?after=0") {
            header(
                key = HttpHeaders.Accept,
                value = "text/html,application/json",
            )
        }
        assertEquals(ContentType.Application.Json, afterResponse.contentType()?.withoutParameters())
        val afterJson = afterResponse.bodyAsText()
        assertFalse("Server started" in afterJson)
        assertTrue("Playing <Episode 1>" in afterJson)
    }

    @Test
    fun `GET logs txt serves downloadable plain text and DELETE clears the buffer`() = testApplication {
        val buffer = LogBuffer(file = createTempDirectory().resolve("server.log"))
        buffer.add("Line one")

        application {
            install(ContentNegotiation) { json() }
            routing { logRoutes(buffer) }
        }

        val download = client.get("/logs.txt")
        assertEquals(HttpStatusCode.OK, download.status)
        assertEquals(ContentType.Text.Plain, download.contentType()?.withoutParameters())
        assertTrue(download.headers[HttpHeaders.ContentDisposition]?.contains("nzbcast-logs.txt") == true)
        assertTrue("Line one" in download.bodyAsText())

        val cleared = client.delete("/logs") {
            header(
                key = HttpHeaders.Host,
                value = "localhost",
            )
            header(
                key = HttpHeaders.Origin,
                value = "http://localhost",
            )
        }
        assertEquals(HttpStatusCode.NoContent, cleared.status)
        assertTrue(buffer.after(-1).isEmpty())
    }
}
