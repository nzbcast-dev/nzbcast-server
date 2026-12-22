package nzbcast.shared

/** The lists of trending titles. A show is in [SHOWS] or, when it is Japanese animation, in [ANIME]. */
enum class TrendingList(val type: MediaType) {
    MOVIES(MediaType.MOVIE),
    SHOWS(MediaType.SHOW),
    ANIME(MediaType.SHOW),
}
