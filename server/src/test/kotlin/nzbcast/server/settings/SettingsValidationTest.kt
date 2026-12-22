package nzbcast.server.settings

import io.ktor.http.Parameters
import nzbcast.server.catalog.TrendingSource
import io.ktor.http.parametersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsValidationTest {
    private fun validFullForm(
        overrides: Map<String, List<String>> = emptyMap(),
        without: Set<String> = emptySet(),
    ): Parameters {
        val base = linkedMapOf(
            "INDEXERS_MANAGED" to listOf("1"),
            "BLOCKS_MANAGED" to listOf("1"),
            "TMDB_READ_TOKEN" to listOf("tmdb-token"),
            "OMDB_API_KEY" to listOf(""),
            "NZBCAST_LANGUAGE" to listOf("en"),
            "NZBCAST_SUBTITLE_LANGUAGE" to listOf(""),
            "NZBCAST_SUBTITLES" to listOf(""),
            "NEWZNAB_SOURCE_SLOT" to listOf("1"),
            "NEWZNAB_NAME" to listOf("Main"),
            "NEWZNAB_URL" to listOf("https://indexer.example/api"),
            "NEWZNAB_API_KEY" to listOf("key-1"),
            "NEWZNAB_ENABLED" to CHECKED_CHECKBOX_VALUES,
            "NEWZNAB_TIMEOUT" to listOf("15"),
            "USENET_HOST" to listOf("news.example.com"),
            "USENET_PORT" to listOf("563"),
            "USENET_TLS" to CHECKED_CHECKBOX_VALUES,
            "USENET_USER" to listOf("user"),
            "USENET_PASS" to listOf(""),
            "USENET_CONNECTIONS" to listOf("20"),
            "NZBCAST_PASSWORD" to listOf(""),
            "NZBCAST_PASSWORD_CONFIRM" to listOf(""),
            "NZBCAST_HOSTNAMES" to listOf("box.tail1234.ts.net, 192.168.1.50, ::1"),
        )
        without.forEach { base.remove(it) }
        base.putAll(overrides)
        return Parameters.build {
            base.forEach { (key, values) ->
                appendAll(
                    name = key,
                    values = values,
                )
            }
        }
    }

    @Test
    fun `valid full form including bare IPv6 hosts passes validation`() {
        val form = validFullForm(
            overrides = mapOf(
                "USENET_HOST" to listOf("2001:db8::1"),
                "USENET_BLOCK_1_SOURCE_SLOT" to listOf(""),
                "USENET_BLOCK_1_HOST" to listOf("::ffff:192.0.2.1"),
                "USENET_BLOCK_1_PORT" to listOf("563"),
                "USENET_BLOCK_1_TLS" to CHECKED_CHECKBOX_VALUES,
                "USENET_BLOCK_1_CONNECTIONS" to listOf("10"),
                "USENET_BLOCK_1_ENABLED" to CHECKED_CHECKBOX_VALUES,
            ),
        )
        val result = validateSettingsForm(
            form = form,
            saved = emptyMap(),
        )
        assertTrue(
            actual = result.isValid,
            message = result.errors.toString(),
        )
        assertEquals(
            expected = 1,
            actual = result.indexers.size,
        )
        assertEquals(
            expected = 1,
            actual = result.blocks.size,
        )
    }

    @Test
    fun `missing required TMDB token and indexer fields fail with section errors`() {
        val form = validFullForm(
            overrides = mapOf(
                "TMDB_READ_TOKEN" to listOf(""),
                "NEWZNAB_URL" to listOf(""),
                "NEWZNAB_API_KEY" to listOf(""),
                "USENET_HOST" to listOf(""),
            ),
        )
        val result = validateSettingsForm(
            form = form,
            saved = emptyMap(),
        )
        assertFalse(result.isValid)
        assertEquals(
            expected = SettingsSection.CATALOG,
            actual = result.firstErrorSection,
        )
        assertTrue(result.errorsForField("TMDB_READ_TOKEN").isNotEmpty())
        assertTrue(result.errorsForField("NEWZNAB_URL").isNotEmpty())
        assertTrue(result.errorsForField("NEWZNAB_API_KEY").isNotEmpty())
        assertTrue(result.errorsForField("USENET_HOST").isNotEmpty())
    }

    @Test
    fun `saved TMDB token and matching-URL indexer key satisfy required checks when input is blank`() {
        val saved = mapOf(
            "TMDB_READ_TOKEN" to "saved-tmdb",
            "NEWZNAB_URL" to "https://indexer.example/api",
            "NEWZNAB_API_KEY" to "saved-key",
        )
        val form = validFullForm(
            overrides = mapOf(
                "TMDB_READ_TOKEN" to listOf(""),
                "NEWZNAB_API_KEY" to listOf(""),
            ),
        )
        val result = validateSettingsForm(
            form = form,
            saved = saved,
        )
        assertTrue(
            actual = result.isValid,
            message = result.errors.toString(),
        )
    }

    @Test
    fun `changing indexer URL without typing a new key fails validation`() {
        val saved = mapOf(
            "TMDB_READ_TOKEN" to "saved-tmdb",
            "NEWZNAB_URL" to "https://indexer.example/api",
            "NEWZNAB_API_KEY" to "saved-key",
        )
        val form = validFullForm(
            overrides = mapOf(
                "NEWZNAB_URL" to listOf("https://attacker.example/api"),
                "NEWZNAB_API_KEY" to listOf(""),
            ),
        )
        val result = validateSettingsForm(
            form = form,
            saved = saved,
        )
        assertFalse(result.isValid)
        assertTrue(result.errorsForField("NEWZNAB_API_KEY").isNotEmpty())
    }

    @Test
    fun `at least one indexer must exist and be enabled`() {
        val noIndexers = validFullForm(
            without = setOf(
                "NEWZNAB_SOURCE_SLOT",
                "NEWZNAB_NAME",
                "NEWZNAB_URL",
                "NEWZNAB_API_KEY",
                "NEWZNAB_ENABLED",
                "NEWZNAB_TIMEOUT",
            ),
        )
        val noIndexerResult = validateSettingsForm(
            form = noIndexers,
            saved = emptyMap(),
        )
        assertFalse(noIndexerResult.isValid)
        assertTrue(noIndexerResult.errorsForField("INDEXERS").isNotEmpty())

        val allDisabled = validFullForm(
            overrides = mapOf("NEWZNAB_ENABLED" to listOf("false")),
        )
        val disabledResult = validateSettingsForm(
            form = allDisabled,
            saved = emptyMap(),
        )
        assertFalse(disabledResult.isValid)
        assertTrue(disabledResult.errorsForField("INDEXERS").isNotEmpty())
    }

    @Test
    fun `numeric bounds and URL syntax are enforced across primary, indexer, and block rows`() {
        val form = validFullForm(
            overrides = mapOf(
                "NEWZNAB_URL" to listOf("ftp://indexer.example/api"),
                "NEWZNAB_TIMEOUT" to listOf("121"),
                "USENET_PORT" to listOf("65536"),
                "USENET_CONNECTIONS" to listOf("0"),
                "USENET_BLOCK_1_HOST" to listOf("block.example.com:563"),
                "USENET_BLOCK_1_PORT" to listOf("0"),
                "USENET_BLOCK_1_CONNECTIONS" to listOf("201"),
            ),
        )
        val result = validateSettingsForm(
            form = form,
            saved = emptyMap(),
        )
        assertFalse(result.isValid)
        assertTrue(result.errorsForField("NEWZNAB_URL").isNotEmpty())
        assertTrue(result.errorsForField("NEWZNAB_TIMEOUT").isNotEmpty())
        assertTrue(result.errorsForField("USENET_PORT").isNotEmpty())
        assertTrue(result.errorsForField("USENET_CONNECTIONS").isNotEmpty())
        assertTrue(result.errorsForField("USENET_BLOCK_1_HOST").isNotEmpty())
        assertTrue(result.errorsForField("USENET_BLOCK_1_PORT").isNotEmpty())
        assertTrue(result.errorsForField("USENET_BLOCK_1_CONNECTIONS").isNotEmpty())
    }

    @Test
    fun `host validation rejects port suffixes, bracketed IPv6, schemes, paths, and whitespace`() {
        val invalidHosts = listOf(
            "news.example.com:563",
            "[::1]:563",
            "[::1]",
            "https://news.example.com",
            "news.example.com/path",
            "news.example.com?a=1",
            "news.example.com#frag",
            "bad host",
            ":1",
            "1::2::3",
            "999.0.0.1",
        )
        for (badHost in invalidHosts) {
            val form = validFullForm(overrides = mapOf("USENET_HOST" to listOf(badHost)))
            val result = validateSettingsForm(
                form = form,
                saved = emptyMap(),
            )
            assertFalse(
                actual = result.isValid,
                message = "Expected $badHost to be rejected",
            )
            assertTrue(
                actual = result.errorsForField("USENET_HOST").isNotEmpty(),
                message = badHost,
            )
        }
    }

    @Test
    fun `password confirmation mismatch and invalid hostnames are rejected`() {
        val mismatch = validFullForm(
            overrides = mapOf(
                "NZBCAST_PASSWORD" to listOf("new-secret"),
                "NZBCAST_PASSWORD_CONFIRM" to listOf("different"),
                "NZBCAST_HOSTNAMES" to listOf("good.local, bad.local:8700"),
            ),
        )
        val result = validateSettingsForm(
            form = mismatch,
            saved = emptyMap(),
        )
        assertFalse(result.isValid)
        assertTrue(result.errorsForField("NZBCAST_PASSWORD_CONFIRM").isNotEmpty())
        assertTrue(result.errorsForField("NZBCAST_HOSTNAMES").isNotEmpty())

        val withoutConfirmParam = validFullForm(
            overrides = mapOf("NZBCAST_PASSWORD" to listOf("new-secret")),
            without = setOf("NZBCAST_PASSWORD_CONFIRM"),
        )
        assertTrue(
            validateSettingsForm(
                form = withoutConfirmParam,
                saved = emptyMap(),
            ).isValid,
        )
    }

    @Test
    fun `line breaks in secrets or names are rejected before cleaning`() {
        val form = validFullForm(
            overrides = mapOf(
                "TMDB_READ_TOKEN" to listOf("token\ninjected"),
                "NEWZNAB_NAME" to listOf("bad\rname"),
                "USENET_PASS" to listOf("pass\nQUIT"),
                "NZBCAST_HOSTNAMES" to listOf("ok.local\nX"),
            ),
        )
        val result = validateSettingsForm(
            form = form,
            saved = emptyMap(),
        )
        assertFalse(result.isValid)
        assertTrue(result.errorsForField("TMDB_READ_TOKEN").isNotEmpty())
        assertTrue(result.errorsForField("NEWZNAB_NAME").isNotEmpty())
        assertTrue(result.errorsForField("USENET_PASS").isNotEmpty())
        assertTrue(result.errorsForField("NZBCAST_HOSTNAMES").isNotEmpty())
    }

    @Test
    fun `checkbox parsing reads last value and reordered indexers retain secrets by source slot`() {
        val saved = mapOf(
            "TMDB_READ_TOKEN" to "tmdb",
            "NEWZNAB_URL" to "https://one.example/api",
            "NEWZNAB_API_KEY" to "key-one",
            "NEWZNAB_2_URL" to "https://two.example/api",
            "NEWZNAB_2_API_KEY" to "key-two",
            "NEWZNAB_3_URL" to "https://three.example/api",
            "NEWZNAB_3_API_KEY" to "key-three",
            "USENET_HOST" to "news.example.com",
            "USENET_PASS" to "usenet-pass",
        )
        val form = validFullForm(
            overrides = mapOf(
                // Slot 2 moved to slot 1 (unchanged URL -> keeps key-two)
                "NEWZNAB_SOURCE_SLOT" to listOf("2"),
                "NEWZNAB_NAME" to listOf("Two"),
                "NEWZNAB_URL" to listOf("https://two.example/api"),
                "NEWZNAB_API_KEY" to listOf(""),
                "NEWZNAB_ENABLED" to CHECKED_CHECKBOX_VALUES,
                "NEWZNAB_TIMEOUT" to listOf("20"),
                // Slot 1 moved to slot 2 (changed URL without new key -> drops key-one, typed new key)
                "NEWZNAB_2_SOURCE_SLOT" to listOf("1"),
                "NEWZNAB_2_NAME" to listOf("OneMoved"),
                "NEWZNAB_2_URL" to listOf("https://one-moved.example/api"),
                "NEWZNAB_2_API_KEY" to listOf("new-key-one"),
                "NEWZNAB_2_ENABLED" to listOf("false"),
                "NEWZNAB_2_TIMEOUT" to listOf("45"),
                // Newly added slot 3 with blank source slot must not inherit saved slot 3's key
                "NEWZNAB_3_SOURCE_SLOT" to listOf(""),
                "NEWZNAB_3_NAME" to listOf("Fresh"),
                "NEWZNAB_3_URL" to listOf("https://three.example/api"),
                "NEWZNAB_3_API_KEY" to listOf(""),
                "NEWZNAB_3_ENABLED" to CHECKED_CHECKBOX_VALUES,
                "NEWZNAB_3_TIMEOUT" to listOf("15"),
            ),
        )

        val validation = validateSettingsForm(
            form = form,
            saved = saved,
        )
        assertFalse(validation.isValid)
        assertTrue(validation.errorsForField("NEWZNAB_3_API_KEY").isNotEmpty())

        // Now supply a key for row 3 and remove row 2 to verify compaction & stale key removal.
        val compactedForm = validFullForm(
            overrides = mapOf(
                "NEWZNAB_SOURCE_SLOT" to listOf("2"),
                "NEWZNAB_NAME" to listOf("Two"),
                "NEWZNAB_URL" to listOf("https://two.example/api"),
                "NEWZNAB_API_KEY" to listOf(""),
                "NEWZNAB_ENABLED" to CHECKED_CHECKBOX_VALUES,
                "NEWZNAB_TIMEOUT" to listOf("20"),
                "NEWZNAB_3_SOURCE_SLOT" to listOf(""),
                "NEWZNAB_3_NAME" to listOf("Fresh"),
                "NEWZNAB_3_URL" to listOf("https://four.example/api"),
                "NEWZNAB_3_API_KEY" to listOf("key-four"),
                "NEWZNAB_3_ENABLED" to listOf("false"),
                "NEWZNAB_3_TIMEOUT" to listOf("30"),
            ),
        )
        assertTrue(
            validateSettingsForm(
                form = compactedForm,
                saved = saved,
            ).isValid,
        )
        val next = SettingsValidator.applySettingsForm(
            form = compactedForm,
            saved = saved,
        )
        assertEquals(
            expected = "https://two.example/api",
            actual = next["NEWZNAB_URL"],
        )
        assertEquals(
            expected = "key-two",
            actual = next["NEWZNAB_API_KEY"],
        )
        assertEquals(
            expected = "true",
            actual = next["NEWZNAB_ENABLED"],
        )
        assertEquals(
            expected = "https://four.example/api",
            actual = next["NEWZNAB_2_URL"],
        )
        assertEquals(
            expected = "key-four",
            actual = next["NEWZNAB_2_API_KEY"],
        )
        assertEquals(
            expected = "false",
            actual = next["NEWZNAB_2_ENABLED"],
        )
        assertNull(next["NEWZNAB_3_URL"])
        assertNull(next["NEWZNAB_3_API_KEY"])
    }

    @Test
    fun `explicit clear checkboxes remove secrets and managed blocks delete all removed block servers`() {
        val saved = mapOf(
            "TMDB_READ_TOKEN" to "tmdb",
            "OMDB_API_KEY" to "omdb-secret",
            "USENET_HOST" to "news.example.com",
            "USENET_PASS" to "usenet-secret",
            "USENET_BLOCK_1_HOST" to "block1.example.com",
            "USENET_BLOCK_1_PASS" to "block1-secret",
            "USENET_BLOCK_2_HOST" to "block2.example.com",
            "USENET_BLOCK_2_PASS" to "block2-secret",
        )
        val clearForm = validFullForm(
            overrides = mapOf(
                "CLEAR_OMDB_API_KEY" to listOf("true"),
                "CLEAR_USENET_PASS" to listOf("on"),
                "USENET_TLS" to listOf("false"),
                "USENET_BLOCK_2_SOURCE_SLOT" to listOf("2"),
                "USENET_BLOCK_2_HOST" to listOf("block2.example.com"),
                "USENET_BLOCK_2_PORT" to listOf("119"),
                "USENET_BLOCK_2_TLS" to listOf("false"),
                "USENET_BLOCK_2_PASS" to listOf(""),
                "CLEAR_USENET_BLOCK_2_PASS" to listOf("true"),
                "USENET_BLOCK_2_ENABLED" to CHECKED_CHECKBOX_VALUES,
            ),
        )
        val updated = SettingsValidator.applySettingsForm(
            form = clearForm,
            saved = saved,
        )
        assertNull(updated["OMDB_API_KEY"])
        assertNull(updated["USENET_PASS"])
        assertEquals(
            expected = "false",
            actual = updated["USENET_TLS"],
        )
        assertEquals(
            expected = "block2.example.com",
            actual = updated["USENET_BLOCK_1_HOST"],
        )
        assertEquals(
            expected = "119",
            actual = updated["USENET_BLOCK_1_PORT"],
        )
        assertEquals(
            expected = "false",
            actual = updated["USENET_BLOCK_1_TLS"],
        )
        assertNull(updated["USENET_BLOCK_1_PASS"])
        assertNull(updated["USENET_BLOCK_2_HOST"])
        assertNull(updated["USENET_BLOCK_2_PASS"])

        // Removing the last block server with BLOCKS_MANAGED=1 clears all USENET_BLOCK_* keys.
        val noBlocksForm = validFullForm()
        val clearedBlocks = SettingsValidator.applySettingsForm(
            form = noBlocksForm,
            saved = saved,
        )
        assertTrue(clearedBlocks.keys.none { it.startsWith("USENET_BLOCK_") })
    }

    @Test
    fun `partial form without managed markers preserves omitted block servers`() {
        val saved = mapOf(
            "NEWZNAB_URL" to "https://indexer.example/api",
            "NEWZNAB_API_KEY" to "key",
            "USENET_HOST" to "news.example.com",
            "USENET_PASS" to "pass",
            "USENET_BLOCK_1_HOST" to "block.example.com",
            "USENET_BLOCK_1_PASS" to "block-pass",
        )
        val partial = parametersOf(
            "NEWZNAB_URL" to listOf("https://indexer.example/api"),
            "NEWZNAB_API_KEY" to listOf(""),
            "USENET_HOST" to listOf("news.example.com"),
            "USENET_PASS" to listOf(""),
        )
        assertEquals(
            expected = saved,
            actual = SettingsValidator.applySettingsForm(
                form = partial,
                saved = saved,
            ),
        )
    }

    @Test
    fun `plus-prefixed numeric fields and invalid indexer URL hosts or schemes are rejected`() {
        val plusAndBadUrls = listOf(
            "http:indexer.example/api",
            "https://my_indexer.example/api",
            "https://m\u00fcnchen.example/api",
        )
        for (badUrl in plusAndBadUrls) {
            val form = validFullForm(
                overrides = mapOf(
                    "NEWZNAB_URL" to listOf(badUrl),
                    "NEWZNAB_TIMEOUT" to listOf("+15"),
                    "USENET_PORT" to listOf("+563"),
                    "USENET_CONNECTIONS" to listOf("+20"),
                ),
            )
            val result = validateSettingsForm(
                form = form,
                saved = emptyMap(),
            )
            assertFalse(
                actual = result.isValid,
                message = "Expected $badUrl to fail",
            )
            assertTrue(
                actual = result.errorsForField("NEWZNAB_URL").isNotEmpty(),
                message = badUrl,
            )
            assertTrue(result.errorsForField("NEWZNAB_TIMEOUT").isNotEmpty())
            assertTrue(result.errorsForField("USENET_PORT").isNotEmpty())
            assertTrue(result.errorsForField("USENET_CONNECTIONS").isNotEmpty())
        }

        val validUrls = listOf(
            "http://[::1]:8080/api",
            "http://localhost:9117/api",
            "https://127.0.0.1:8443/api",
        )
        for (goodUrl in validUrls) {
            val form = validFullForm(overrides = mapOf("NEWZNAB_URL" to listOf(goodUrl)))
            val result = validateSettingsForm(
                form = form,
                saved = emptyMap(),
            )
            assertTrue(
                actual = result.isValid,
                message = "Expected $goodUrl to pass: ${result.errors}",
            )
        }
    }

    @Test
    fun `max video quality accepts 2160p, 1080p, 720p or blank and rejects unknown values`() {
        for (valid in listOf("", "2160p", "1080p", "720p")) {
            val result = validateSettingsForm(
                form = validFullForm(overrides = mapOf("NZBCAST_MAX_QUALITY" to listOf(valid))),
                saved = emptyMap(),
            )
            assertTrue(
                actual = result.isValid,
                message = "Expected '$valid' to pass: ${result.errors}",
            )
        }

        val invalid = validateSettingsForm(
            form = validFullForm(overrides = mapOf("NZBCAST_MAX_QUALITY" to listOf("480p"))),
            saved = emptyMap(),
        )
        assertFalse(invalid.isValid)
        assertEquals(
            expected = SettingsSection.CATALOG,
            actual = invalid.firstErrorSection,
        )
        assertTrue(invalid.errorsForField("NZBCAST_MAX_QUALITY").isNotEmpty())
    }

    @Test
    fun `trending needs at least one source, and all of them is the default`() {
        fun form(vararg sources: String) =
            validFullForm(overrides = mapOf("NZBCAST_TRENDING_SOURCES" to listOf("") + sources))

        val none = validateSettingsForm(
            form = form(),
            saved = emptyMap(),
        )
        assertTrue(none.errorsForField("NZBCAST_TRENDING_SOURCES").isNotEmpty())

        val all = applySettingsFormValues(
            form = form(*TrendingSource.entries.map { it.code }.toTypedArray()),
            saved = mapOf("NZBCAST_TRENDING_SOURCES" to "hulu"),
        )
        assertFalse("NZBCAST_TRENDING_SOURCES" in all)
    }

    @Test
    fun `region accepts a known country or blank and rejects others`() {
        fun errors(region: String) = validateSettingsForm(
            form = validFullForm(overrides = mapOf("NZBCAST_REGION" to listOf(region))),
            saved = emptyMap(),
        ).errorsForField("NZBCAST_REGION")

        assertTrue(errors("").isEmpty())
        assertTrue(errors("GB").isEmpty())
        assertTrue(errors("ZZ").isNotEmpty())
    }
}

private val CHECKED_CHECKBOX_VALUES = listOf(
    "false",
    "true",
)
