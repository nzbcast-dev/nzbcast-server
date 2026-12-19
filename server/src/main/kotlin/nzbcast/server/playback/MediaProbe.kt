package nzbcast.server.playback

import io.github.carterhudson.usenet.ktor.StreamRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import nzbcast.api.ProbedMedia
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

/** Longer than ffprobe takes to read a release's header over Usenet, short enough to give up on a dead one. */
private val PROBE_TIMEOUT = 60.seconds

/** Reads what a registered stream holds with ffprobe, once per stream. */
class MediaProbe(
    private val streams: StreamRegistry,
    private val streamBaseUrl: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    /** One probe per stream, shared by every request for it: a seek must not wait for ffprobe again. */
    private val probes = ConcurrentHashMap<String, Deferred<ProbedMedia?>>()

    /** Null for an id the server never handed out, a release ffprobe finds no video in, or ffprobe failing. */
    suspend fun media(id: String): ProbedMedia? {
        val file = streams.get(id) ?: return null
        val url = "$streamBaseUrl/stream/$id"
        return probes.sharedResult(key = id) {
            scope.async {
                probe(
                    url = url,
                    fallbackSizeBytes = file.size,
                )
            }
        }
    }

    override fun close() {
        scope.cancel()
    }

    private suspend fun probe(
        url: String,
        fallbackSizeBytes: Long,
    ): ProbedMedia? = withContext(ioDispatcher) {
        val process = ProcessBuilder("ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", url)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        // Killing ffprobe is what ends the blocking read below; interrupting the thread would not.
        val deadline = launch {
            delay(PROBE_TIMEOUT)
            process.destroyForcibly()
        }
        try {
            val output = runInterruptible(ioDispatcher) { process.inputStream.bufferedReader().readText() }
            parseProbedMedia(
                json = output,
                fallbackSizeBytes = fallbackSizeBytes,
            )
        } finally {
            deadline.cancel()
            process.destroyForcibly()
        }
    }
}

/**
 * What [start] gives for [key], shared by every caller while it runs and kept once it is not null. A null or failed
 * result is forgotten, so a later call tries again. An [IOException] (ffprobe missing or killed) gives null.
 */
internal suspend fun <T : Any> ConcurrentHashMap<String, Deferred<T?>>.sharedResult(
    key: String,
    start: () -> Deferred<T?>,
): T? {
    val running = computeIfAbsent(key) { start() }
    val result = try {
        running.await()
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        val _ = remove(key, running)
        if (exception !is IOException) throw exception
        println("ffprobe failed: ${exception.message}")
        null
    }
    if (result == null) {
        val _ = remove(key, running)
    }
    return result
}
