package nzbcast.server.sources

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MergeResultsTest {
    private fun item(
        guid: String,
        title: String,
    ) = NewznabItem(
        guid = guid,
        title = title,
        link = "https://indexer/get/$guid",
        sizeBytes = 1,
        published = null,
    )

    @Test
    fun `merging keeps the first indexer's copy of a release both list and skips one that failed`() {
        val merged = mergeResults(
            listOf(
                Result.success(listOf(item(guid = "a1", title = "Movie.2021.1080p.WEB"))),
                Result.failure(IOException("down")),
                Result.success(
                    listOf(
                        item(guid = "b1", title = "movie.2021.1080p.web"),
                        item(guid = "b2", title = "Movie.2021.2160p.WEB"),
                    ),
                ),
            ),
        )

        assertEquals(
            expected = listOf("a1", "b2"),
            actual = merged.map { it.guid },
        )
    }

    @Test
    fun `merging fails only when every indexer failed`() {
        assertFailsWith<IOException> {
            mergeResults(
                listOf(
                    Result.failure(IOException("first down")),
                    Result.failure(IOException("second down")),
                ),
            )
        }
    }
}
