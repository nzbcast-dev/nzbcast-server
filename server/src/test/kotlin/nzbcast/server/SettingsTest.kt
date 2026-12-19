package nzbcast.server

import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    @Test
    fun `server env is read as written, and the environment wins over it`() {
        val config = createTempDirectory()
        config.resolve("nzbcast").createDirectories().resolve("server.env").writeText(
            "NZBCAST_PASSWORD=\"quoted\\back\"\nUSENET_HOST=file.example.com\n",
        )
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "XDG_CONFIG_HOME" to config.toString(),
                "USENET_HOST" to "environment.example.com",
            ),
        )
        assertEquals("\"quoted\\back\"", settings.password)
        assertEquals("environment.example.com", settings.usenet.host)
    }

    @Test
    fun `extra indexers follow the first in number order and ones without a URL are left out`() {
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NEWZNAB_URL" to "https://first/api",
                "NEWZNAB_API_KEY" to "key1",
                "NEWZNAB_3_URL" to "https://third/api",
                "NEWZNAB_3_API_KEY" to "key3",
                "NEWZNAB_2_URL" to " https://second/api ",
                "NEWZNAB_2_API_KEY" to "key2",
                "NEWZNAB_4_URL" to "",
                "NEWZNAB_4_API_KEY" to "key4",
            ),
        )

        assertEquals(
            expected = listOf(
                IndexerSettings(
                    url = "https://first/api",
                    apiKey = "key1",
                ),
                IndexerSettings(
                    url = "https://second/api",
                    apiKey = "key2",
                ),
                IndexerSettings(
                    url = "https://third/api",
                    apiKey = "key3",
                ),
            ),
            actual = settings.indexers,
        )
    }

    @Test
    fun `explicit config and data dir overrides win on every OS`() {
        val config = createTempDirectory()
        val data = createTempDirectory()
        val settings = Settings.fromEnvironment(
            processEnvironment = mapOf(
                "NZBCAST_CONFIG_DIR" to config.toString(),
                "NZBCAST_DATA_DIR" to data.toString(),
                "APPDATA" to "/ignored/appdata",
                "LOCALAPPDATA" to "/ignored/localappdata",
                "XDG_CONFIG_HOME" to "/ignored/xdg-config",
                "XDG_DATA_HOME" to "/ignored/xdg-data",
            ),
            osName = "Windows 11",
        )
        assertEquals(config.resolve("server.env"), settings.environmentFile)
        assertEquals(data.resolve("library.db"), settings.libraryFile)
    }

    @Test
    fun `Windows defaults use APPDATA and LOCALAPPDATA`() {
        val settings = Settings.fromEnvironment(
            processEnvironment = mapOf(
                "USERPROFILE" to "/users/viewer",
                "APPDATA" to "/users/viewer/AppData/Roaming",
                "LOCALAPPDATA" to "/users/viewer/AppData/Local",
            ),
            osName = "Windows 11",
        )
        assertEquals(Path("/users/viewer/AppData/Roaming/nzbcast/server.env"), settings.environmentFile)
        assertEquals(Path("/users/viewer/AppData/Local/nzbcast/library.db"), settings.libraryFile)
    }

    @Test
    fun `macOS and Linux default to XDG directories under HOME`() {
        for (os in listOf("Mac OS X", "Linux")) {
            val settings = Settings.fromEnvironment(
                processEnvironment = mapOf("HOME" to "/users/viewer"),
                osName = os,
            )
            assertEquals(Path("/users/viewer/.config/nzbcast/server.env"), settings.environmentFile)
            assertEquals(Path("/users/viewer/.local/share/nzbcast/library.db"), settings.libraryFile)
        }
    }
}
