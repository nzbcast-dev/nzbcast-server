package nzbcast.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KnownHostsTest {
    @Test
    fun `a request naming another site's host is refused, its addresses and names are not`() = testApplication {
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NZBCAST_HOSTNAMES" to "box.tail1234.ts.net, media.example.com",
            ),
        )
        application {
            module(
                dependencies = org.koin.dsl.module {},
                settings = settings,
                access = Access(
                    password = null,
                    secret = ByteArray(32),
                ),
            )
        }
        suspend fun statusFor(host: String) = client.get("/health") { header(HttpHeaders.Host, host) }.status

        assertEquals(HttpStatusCode.Forbidden, statusFor("attacker.example"))
        listOf("localhost:8700", "192.168.1.20", "[fe80::1%25eth0]:8700", "box.tail1234.ts.net", "Media.Example.com")
            .forEach { assertEquals(HttpStatusCode.OK, statusFor(it), it) }
    }

    @Test
    fun `host names are matched whole, without their port`() {
        val names = setOf("nzbcast", "nzbcast.local")
        assertTrue(isKnownHost(host = "nzbcast.local:80", names = names))
        assertTrue(isKnownHost(host = "nzbcast.local.", names = names))
        assertFalse(isKnownHost(host = "nzbcast.local.attacker.example", names = names))
        assertFalse(isKnownHost(host = "1.2.3.4.attacker.example", names = names))
    }
}
