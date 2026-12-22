package nzbcast.shared

/** What TMDB can sort all its titles by. It sorts names too, but often by the original one, so that is left out. */
enum class TitleSort {
    POPULARITY,
    RELEASE_DATE,

    /** TMDB users' average, not the scores in [Ratings] from elsewhere. */
    RATING,
}
