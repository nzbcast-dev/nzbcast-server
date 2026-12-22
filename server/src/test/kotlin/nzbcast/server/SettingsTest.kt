package nzbcast.server

import nzbcast.server.catalog.TrendingSource
import nzbcast.server.sources.MaxQuality
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
        assertEquals(
            expected = "\"quoted\\back\"",
            actual = settings.password,
        )
        assertEquals(
            expected = "environment.example.com",
            actual = settings.usenet.host,
        )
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
        assertEquals(
            expected = config.resolve("server.env"),
            actual = settings.environmentFile,
        )
        assertEquals(
            expected = data.resolve("library.db"),
            actual = settings.libraryFile,
        )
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
        assertEquals(
            expected = Path("/users/viewer/AppData/Roaming/nzbcast/server.env"),
            actual = settings.environmentFile,
        )
        assertEquals(
            expected = Path("/users/viewer/AppData/Local/nzbcast/library.db"),
            actual = settings.libraryFile,
        )
    }

    @Test
    fun `macOS and Linux default to XDG directories under HOME`() {
        val operatingSystems = listOf(
            "Mac OS X",
            "Linux",
        )
        for (os in operatingSystems) {
            val settings = Settings.fromEnvironment(
                processEnvironment = mapOf("HOME" to "/users/viewer"),
                osName = os,
            )
            assertEquals(
                expected = Path("/users/viewer/.config/nzbcast/server.env"),
                actual = settings.environmentFile,
            )
            assertEquals(
                expected = Path("/users/viewer/.local/share/nzbcast/library.db"),
                actual = settings.libraryFile,
            )
        }
    }

    @Test
    fun `indexer name, enabled flag, and clamped timeout are read from environment`() {
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NEWZNAB_URL" to "https://first/api",
                "NEWZNAB_API_KEY" to "key1",
                "NEWZNAB_NAME" to "  Main  ",
                "NEWZNAB_TIMEOUT" to "30",
                "NEWZNAB_2_URL" to "https://disabled/api",
                "NEWZNAB_2_API_KEY" to "key2",
                "NEWZNAB_2_ENABLED" to "false",
                "NEWZNAB_3_URL" to "https://clamped-low/api",
                "NEWZNAB_3_API_KEY" to "key3",
                "NEWZNAB_3_TIMEOUT" to "1",
                "NEWZNAB_4_URL" to "https://clamped-high/api",
                "NEWZNAB_4_API_KEY" to "key4",
                "NEWZNAB_4_TIMEOUT" to "999",
            ),
        )

        assertEquals(
            expected = listOf(
                IndexerSettings(
                    url = "https://first/api",
                    apiKey = "key1",
                    name = "Main",
                    enabled = true,
                    timeoutSeconds = 30,
                ),
                IndexerSettings(
                    url = "https://clamped-low/api",
                    apiKey = "key3",
                    name = null,
                    enabled = true,
                    timeoutSeconds = 3,
                ),
                IndexerSettings(
                    url = "https://clamped-high/api",
                    apiKey = "key4",
                    name = null,
                    enabled = true,
                    timeoutSeconds = 120,
                ),
            ),
            actual = settings.indexers,
        )
    }

    @Test
    fun `disabling the primary indexer still reports missing when its URL or key is blank`() {
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "TMDB_READ_TOKEN" to "token",
                "USENET_HOST" to "news.example.com",
                "NEWZNAB_ENABLED" to "false",
                "NEWZNAB_2_URL" to "https://backup/api",
                "NEWZNAB_2_API_KEY" to "key2",
            ),
        )

        assertTrue("NEWZNAB_URL" in settings.missing)
        assertTrue("NEWZNAB_API_KEY" in settings.missing)
        assertEquals(
            expected = listOf(
                IndexerSettings(
                    url = "https://backup/api",
                    apiKey = "key2",
                ),
            ),
            actual = settings.indexers,
        )
    }

    @Test
    fun `usenet TLS defaults from port and can be overridden, and disabled blocks are excluded`() {
        val settings = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "USENET_HOST" to "news.example.com",
                "USENET_PORT" to "563",
                "USENET_TLS" to "false",
                "USENET_BLOCK_1_HOST" to "block1.example.com",
                "USENET_BLOCK_1_PORT" to "119",
                "USENET_BLOCK_1_TLS" to "true",
                "USENET_BLOCK_2_HOST" to "block2.example.com",
                "USENET_BLOCK_2_ENABLED" to "false",
                "USENET_BLOCK_3_HOST" to "block3.example.com",
                "USENET_BLOCK_3_PORT" to "119",
            ),
        )

        assertFalse(settings.usenet.tls)
        assertEquals(
            expected = 2,
            actual = settings.usenetBlocks.size,
        )
        assertEquals(
            expected = "block1.example.com",
            actual = settings.usenetBlocks[0].host,
        )
        assertTrue(settings.usenetBlocks[0].tls)
        assertEquals(
            expected = "block3.example.com",
            actual = settings.usenetBlocks[1].host,
        )
        assertFalse(settings.usenetBlocks[1].tls)
    }

    @Test
    fun `max quality parses 2160p, 1080p, 720p and defaults to 1080p`() {
        fun maxQuality(value: String?): MaxQuality = Settings.fromEnvironment(
            buildMap {
                put("HOME", "/nonexistent")
                if (value != null) put("NZBCAST_MAX_QUALITY", value)
            },
        ).maxQuality

        assertEquals(MaxQuality.HD_1080P, maxQuality(null))
        assertEquals(MaxQuality.HD_1080P, maxQuality(""))
        assertEquals(MaxQuality.HD_1080P, maxQuality("unknown"))
        assertEquals(MaxQuality.UHD_4K, maxQuality("2160p"))
        assertEquals(MaxQuality.UHD_4K, maxQuality("4k"))
        assertEquals(MaxQuality.HD_1080P, maxQuality("1080p"))
        assertEquals(MaxQuality.HD_720P, maxQuality("720p"))
    }

    @Test
    fun `region takes a country code and defaults to the United States`() {
        fun region(value: String): String = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NZBCAST_REGION" to value,
            ),
        ).region.code

        assertEquals("US", region(""))
        assertEquals("US", region("unknown"))
        assertEquals("GB", region("gb"))
    }

    @Test
    fun `trending sources are read by name and default to all`() {
        fun sources(value: String): Set<TrendingSource> = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NZBCAST_TRENDING_SOURCES" to value,
            ),
        ).trendingSources

        assertEquals(TrendingSource.ALL, sources(""))
        assertEquals(TrendingSource.ALL, sources("unknown"))
        assertEquals(setOf(TrendingSource.NETFLIX, TrendingSource.HULU), sources("Netflix, hulu"))
    }

    @Test
    fun `next-episode pre-warming defaults to true and can be disabled`() {
        val defaultSettings = Settings.fromEnvironment(mapOf("HOME" to "/nonexistent"))
        assertTrue(defaultSettings.prewarmNextEpisode)

        val disabled = Settings.fromEnvironment(
            mapOf(
                "HOME" to "/nonexistent",
                "NZBCAST_PREWARM_NEXT_EPISODE" to "false",
            ),
        )
        assertFalse(disabled.prewarmNextEpisode)
    }
}
