package nzbcast.server.catalog

/**
 * Where a trending title has to be offered to be listed (NZBCAST_TRENDING_SOURCES, a comma-separated list of [code]s):
 * a major streaming service, or for movies any store that rents or sells them. [providerIds] are TMDB's: a service has
 * one for each plan, and for each store that resells it.
 */
enum class TrendingSource(
    val code: String,
    val label: String,
    val providerIds: Set<Int> = emptySet(),
) {
    NETFLIX(
        code = "netflix",
        label = "Netflix",
        providerIds = setOf(8, 1796),
    ),
    HULU(
        code = "hulu",
        label = "Hulu",
        providerIds = setOf(15),
    ),
    HBO_MAX(
        code = "hbo",
        label = "HBO Max",
        providerIds = setOf(1899, 1825),
    ),
    PRIME_VIDEO(
        code = "prime",
        label = "Prime Video",
        providerIds = setOf(9, 119, 613, 2100),
    ),
    DISNEY_PLUS(
        code = "disney",
        label = "Disney+",
        providerIds = setOf(337),
    ),
    PARAMOUNT_PLUS(
        code = "paramount",
        label = "Paramount+",
        providerIds = setOf(531, 582, 633, 1853, 2303, 2304, 2616),
    ),
    APPLE_TV(
        code = "apple",
        label = "Apple TV",
        providerIds = setOf(350, 2243),
    ),
    PEACOCK(
        code = "peacock",
        label = "Peacock",
        providerIds = setOf(386, 387, 2553),
    ),
    RENT_OR_BUY(
        code = "rent",
        label = "Movies to rent or buy",
    ),
    ;

    companion object {
        val ALL: Set<TrendingSource> = entries.toSet()

        fun fromCode(code: String): TrendingSource? = entries.firstOrNull { it.code == code.trim().lowercase() }

        /** [ALL] when the setting is blank or names none of them. */
        fun fromSetting(value: String?): Set<TrendingSource> = value.orEmpty()
            .split(",")
            .mapNotNull(::fromCode)
            .toSet()
            .ifEmpty { ALL }

        /** The setting for [sources]; blank for all of them, so one added later is on too. */
        fun toSetting(sources: Set<TrendingSource>): String =
            if (sources == ALL) "" else sources.sorted().joinToString(",") { it.code }
    }
}
