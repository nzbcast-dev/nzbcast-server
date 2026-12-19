package nzbcast.server.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import nzbcast.api.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class) // currentTime
class FirstSuccessTest {
    @Test
    fun `dead releases are tried three at a time and the first ready wins`() = runTest {
        // a, b, c, d and g die after 5 s; e is ready after 10 s; f would be ready later but is cancelled.
        val readyAfter = mapOf("e" to 10_000L, "f" to 20_000L)
        val started = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val winner = firstSuccess(
            candidates = listOf("a", "b", "c", "d", "e", "f", "g"),
            parallelism = 3,
            grace = 10.seconds,
            keepStarting = { true },
            onStarted = { started += it },
            onUnavailable = { candidate, _ -> failed += candidate },
            attempt = { candidate ->
                val ready = readyAfter[candidate]
                delay(ready ?: 5_000)
                if (ready != null) Outcome.Ok("stream-$candidate") else Outcome.Unavailable("Usenet", "dead")
            },
        )
        assertEquals("e" to "stream-e", winner)
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g"), started)
        assertEquals(listOf("a", "b", "c", "d"), failed)
        // a, b, c died at 5 s and d, e, f took their places; d died at 10 s and g started; e was ready at 15 s.
        assertEquals(15_000, currentTime)
    }

    @Test
    fun `a better release ready within the grace wins`() = runTest {
        val winner = raceTwo(bestReadyAfter = 12_000)
        assertEquals("best" to "stream-best", winner)
        assertEquals(12_000, currentTime)
    }

    @Test
    fun `a better release too slow for the grace loses`() = runTest {
        val winner = raceTwo(bestReadyAfter = 30_000)
        assertEquals("second" to "stream-second", winner)
        assertEquals(15_000, currentTime) // second was ready at 5 s, plus 10 s of grace
    }

    private suspend fun raceTwo(bestReadyAfter: Long) = firstSuccess(
        candidates = listOf("best", "second"),
        parallelism = 2,
        grace = 10.seconds,
        keepStarting = { true },
        onStarted = {},
        onUnavailable = { _, _ -> },
        attempt = { candidate ->
            delay(if (candidate == "best") bestReadyAfter else 5_000)
            Outcome.Ok("stream-$candidate")
        },
    )
}
