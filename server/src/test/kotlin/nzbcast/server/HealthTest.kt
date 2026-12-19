package nzbcast.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class HealthTest {
    @Test
    fun `health says unconfigured until every required value is set`() = testApplication {
        val settings = Settings.fromEnvironment(mapOf("HOME" to "/nonexistent", "TMDB_READ_TOKEN" to "token"))
        // Routes inject lazily, so /health needs no bindings.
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
        assertEquals(
            expected = "unconfigured",
            actual = client.get("/health").bodyAsText(),
        )
        assertEquals(
            expected = listOf(
                "NEWZNAB_URL",
                "NEWZNAB_API_KEY",
                "USENET_HOST",
            ),
            actual = settings.missing,
        )
    }
}
