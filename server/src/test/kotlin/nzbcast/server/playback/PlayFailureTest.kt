package nzbcast.server.playback

import nzbcast.api.Outcome
import nzbcast.shared.PlayFailure
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayFailureTest {
    @Test
    fun `no releases at all says so`() {
        assertEquals(
            PlayFailure.NoReleases,
            playFailure(
                releaseIds = emptyList(),
                dead = setOf("a"),
                unreachable = null,
            ),
        )
    }

    @Test
    fun `a service that could not be reached outweighs dead releases`() {
        assertEquals(
            PlayFailure.Unreachable("Usenet"),
            playFailure(
                releaseIds = listOf("a", "b"),
                dead = setOf("a"),
                unreachable = Outcome.Unavailable(
                    service = "Usenet",
                    reason = "timed out",
                ),
            ),
        )
    }

    @Test
    fun `otherwise it counts the dead releases and those left to try`() {
        assertEquals(
            PlayFailure.NothingPlays(
                dead = 2,
                left = 1,
            ),
            playFailure(
                releaseIds = listOf("a", "b", "c"),
                dead = setOf("a", "b", "other title's release"),
                unreachable = null,
            ),
        )
    }
}
