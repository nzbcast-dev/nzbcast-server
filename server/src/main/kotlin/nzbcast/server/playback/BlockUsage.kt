package nzbcast.server.playback

import io.github.carterhudson.usenet.NntpServer
import io.github.carterhudson.usenet.UsenetClient
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes

/** Logs, each minute that any were used, how many articles the block accounts supplied, so the Logs page shows it. */
suspend fun reportBlockUsage(
    client: UsenetClient,
    blocks: List<NntpServer>,
) {
    var reported = client.articlesFromFallbacks()
    while (true) {
        delay(1.minutes)
        val now = client.articlesFromFallbacks()
        val added = now.zip(reported) { total, before -> total - before }
        reported = now
        if (added.sum() > 0) println(blockUsageLine(blocks = blocks, added = added))
    }
}

/** "Block accounts supplied 85 articles in the last minute: news.blocknews.net 80, eu.example.net 5". */
internal fun blockUsageLine(
    blocks: List<NntpServer>,
    added: List<Long>,
): String = "Block accounts supplied ${added.sum()} articles in the last minute: " +
    blocks.zip(added)
        .filter { [_, count] -> count > 0 }
        .joinToString { [block, count] -> "${block.host} $count" }
