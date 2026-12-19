package nzbcast.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Why nothing played. The TV words it; the server only says what happened. */
@Serializable
sealed interface PlayFailure {
    /** The indexers list no releases for it. */
    @Serializable
    @SerialName("no-releases")
    data object NoReleases : PlayFailure

    /**
     * No release played, and none failed for want of a service. [dead] releases will never play, found now or on an
     * earlier attempt: articles missing, no video, packed so it cannot stream, incomplete, or stopped mid-play.
     * [left] releases were not tried before the time or attempt limit ran out; trying again tries those.
     */
    @Serializable
    @SerialName("nothing-plays")
    data class NothingPlays(
        val dead: Int,
        val left: Int,
    ) : PlayFailure

    /**
     * A service could not be reached, which says nothing about the releases; trying again may work. The technical
     * reason goes to the server's log, not to the viewer.
     */
    @Serializable
    @SerialName("unreachable")
    data class Unreachable(val service: String) : PlayFailure
}
