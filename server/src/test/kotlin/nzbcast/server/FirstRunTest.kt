package nzbcast.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.testing.testApplication
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FirstRunTest {
    @Test
    fun `a first run with nothing set starts the real services and asks for a password`() = testApplication {
        val data = createTempDirectory()
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NZBCAST_DATA_DIR" to data.toString(),
                "XDG_CONFIG_HOME" to data.resolve("config").toString(),
            ),
        )
        val access = Access(
            password = settings.password,
            secret = readOrCreateSecret(data.resolve("secret.key")),
        )
        application {
            module(
                dependencies = appModule(
                    settings = settings,
                    access = access,
                ),
                settings = settings,
                access = access,
                frontend = { core ->
                    get("/frontend") { call.respondText("signed in without a token: ${core.isSignedIn(null)}") }
                },
            )
        }
        assertEquals("unconfigured", client.get("/health").bodyAsText())
        assertTrue("Set a password first" in client.get("/settings").bodyAsText())
        assertEquals("signed in without a token: false", client.get("/frontend").bodyAsText())
    }
}
