package nzbcast.server.sources

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.CancellationException
import nzbcast.server.logs.redactedMessage
import nzbcast.shared.IndexerStatus
import org.w3c.dom.Element
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory

/** Searches one Newznab indexer. Results come back as RSS XML, parsed with the JDK. */
class NewznabClient(
    private val http: HttpClient,
    private val baseUrl: String,
    private val apiKey: String,
) {
    suspend fun movie(imdbId: String): List<NewznabItem> = search(
        "t" to "movie",
        "imdbid" to imdbId.removePrefix("tt"),
    )

    suspend fun episode(
        tvdbId: Int,
        season: Int,
        episode: Int,
    ): List<NewznabItem> = search(
        "t" to "tvsearch",
        "tvdbid" to tvdbId.toString(),
        "season" to season.toString(),
        "ep" to episode.toString(),
    )

    /** A free-text search, for releases the indexer has not tied to a show. */
    suspend fun text(query: String): List<NewznabItem> = search(
        "t" to "search",
        "q" to query,
    )

    /**
     * Asks the indexer its name, then runs one search: indexers answer their capabilities without a key, so only a
     * search shows whether the key works.
     */
    suspend fun status(): IndexerStatus = try {
        val caps = http.get(baseUrl) { parameter("t", "caps") }.bodyAsText()
        val name = Regex("""<server[^>]*\btitle="([^"]*)"""")
            .find(caps)
            ?.groupValues
            ?.get(1)
            ?.takeIf { it.isNotBlank() }
            ?: "Indexer"

        search(
            "t" to "search",
            "q" to "test",
        )
        IndexerStatus.Working(name)
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        IndexerStatus.Failed(exception.redactedMessage())
    }

    /** The NZB behind a result's link, which already carries the API key. */
    suspend fun nzb(link: String): ByteArray = http
        .get(link)
        .readRawBytes()

    private suspend fun search(vararg params: Pair<String, String>): List<NewznabItem> {
        val xml = http.get(baseUrl) {
            params.forEach { [name, value] -> parameter(name, value) }
            parameter("limit", "100")
            parameter("apikey", apiKey)
        }.bodyAsText()
        return parseNewznab(xml)
    }
}

internal fun parseNewznab(xml: String): List<NewznabItem> {
    val factory = DocumentBuilderFactory.newInstance()
    // An indexer's answer must not make the server read its own files or expand entities without end.
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    val document = factory.newDocumentBuilder().parse(xml.byteInputStream())
    val root = document.documentElement
    if (root.tagName == "error") error("Indexer error: ${root.getAttribute("description")}")
    val items = document.getElementsByTagName("item")
    return (0 until items.length).mapNotNull { index ->
        val item = items.item(index) as Element
        NewznabItem(
            guid = item.text("guid") ?: return@mapNotNull null,
            title = item.text("title") ?: return@mapNotNull null,
            link = item.text("link") ?: return@mapNotNull null,
            sizeBytes = (item.getElementsByTagName("enclosure").item(0) as? Element)
                ?.getAttribute("length")?.toLongOrNull() ?: 0,
            published = item.text("pubDate")?.let {
                runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME) }.getOrNull()
            },
        )
    }
}

private fun Element.text(tag: String): String? = getElementsByTagName(tag).item(0)?.textContent?.trim()
