package nzbcast.shared

/** The order of a list of titles, by [sort], from the highest value unless [ascending]. */
data class TitleOrder(
    val sort: TitleSort = TitleSort.POPULARITY,
    val ascending: Boolean = false,
)
