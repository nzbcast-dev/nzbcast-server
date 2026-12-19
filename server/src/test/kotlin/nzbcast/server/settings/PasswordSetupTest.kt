package nzbcast.server.settings

import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.server.routing.Route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import nzbcast.server.Access
import nzbcast.server.Settings
import nzbcast.server.logs.LogBuffer
import nzbcast.server.module
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PasswordSetupTest {
    private val config = createTempDirectory()
    private val environmentFile = config.resolve("nzbcast/server.env")

    @Test
    fun `on first run the settings page asks only for a password and the logs refuse`() = testApplication {
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "XDG_CONFIG_HOME" to config.toString(),
            ),
        )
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
        val page = client.get("/settings")
        assertEquals(HttpStatusCode.OK, page.status)
        assertTrue("Set a password first" in page.bodyAsText())
        assertFalse("TMDB_READ_TOKEN" in page.bodyAsText())
        assertEquals(HttpStatusCode.Forbidden, client.get("/logs.txt").status)
    }

    @Test
    fun `a page on another site cannot set the first password`() = testApplication {
        application { routing { setup() } }
        val fromElsewhere = client.submitForm(
            url = "/settings",
            formParameters = choice("hunter2"),
        ) {
            header(HttpHeaders.Host, "nzbcast.local")
            header(HttpHeaders.Origin, "http://attacker.example")
        }
        val withoutOrigin = client.submitForm(
            url = "/settings",
            formParameters = choice("hunter2"),
        ) { header(HttpHeaders.Host, "nzbcast.local") }
        assertEquals(HttpStatusCode.Forbidden, fromElsewhere.status)
        assertEquals(HttpStatusCode.Forbidden, withoutOrigin.status)
        assertFalse(environmentFile.exists())
    }

    @Test
    fun `the server's own page sets the password, entered twice, and restarts`() = testApplication {
        var restarted = false
        application { routing { setup(restart = { restarted = true }) } }
        suspend fun save(confirmation: String) = client.submitForm(
            url = "/settings",
            formParameters = choice(
                password = "hunter2",
                confirmation = confirmation,
            ),
        ) {
            header(HttpHeaders.Host, "nzbcast.local")
            header(HttpHeaders.Origin, "http://nzbcast.local")
        }

        assertEquals(HttpStatusCode.BadRequest, save(confirmation = "hunter3").status)
        assertFalse(environmentFile.exists())
        assertEquals(HttpStatusCode.OK, save(confirmation = "hunter2").status)
        assertEquals("NZBCAST_PASSWORD=hunter2\n", environmentFile.readText())
        assertTrue(restarted)
    }

    private fun Route.setup(restart: () -> Unit = {}) = passwordSetupRoutes(
        environmentFile = environmentFile,
        restart = restart,
    )

    private fun choice(
        password: String,
        confirmation: String = password,
    ) = parameters {
        append("NZBCAST_PASSWORD", password)
        append("confirmation", confirmation)
    }
}
