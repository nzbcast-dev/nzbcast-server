package nzbcast.server.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class MediaProbeTest {
    private fun failed(exception: Exception) = CompletableDeferred<String?>().apply { completeExceptionally(exception) }

    @Test
    fun `a probe that throws is tried again`() = runTest {
        val probes = ConcurrentHashMap<String, Deferred<String?>>()

        assertNull(probes.sharedResult(key = "id") { failed(IOException("ffprobe missing")) })
        assertFails { probes.sharedResult(key = "id") { failed(IllegalStateException("bad output")) } }
        assertEquals(
            expected = "media",
            actual = probes.sharedResult(key = "id") { CompletableDeferred("media") },
        )
    }
}
