package nzbcast.server.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TmdbImagesTest {
    @Test
    fun `English logo wins over one without language`() {
        val images = TmdbImages(
            logos = listOf(
                TmdbImage(filePath = "/plain.png"),
                TmdbImage(filePath = "/english.png", language = "en"),
            ),
        )

        assertEquals(expected = "/english.png", actual = images.logoPath())
    }

    @Test
    fun `logo without language serves when there is no English one`() {
        assertEquals(
            expected = "/plain.png",
            actual = TmdbImages(listOf(TmdbImage(filePath = "/plain.png"))).logoPath(),
        )
    }

    @Test
    fun `SVG logo is asked for as PNG`() {
        assertEquals(
            expected = "/vector.png",
            actual = TmdbImages(listOf(TmdbImage(filePath = "/vector.svg"))).logoPath(),
        )
    }

    @Test
    fun `no logos`() {
        assertNull(TmdbImages().logoPath())
    }
}
