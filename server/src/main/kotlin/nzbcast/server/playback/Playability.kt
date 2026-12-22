package nzbcast.server.playback

/** Whether a title or episode has a release that plays. */
enum class Playability {
    PLAYS,
    NOTHING_PLAYS,

    /** A service could not be reached, which says nothing about the title. */
    UNKNOWN,
}
