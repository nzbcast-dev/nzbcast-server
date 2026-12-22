package nzbcast.shared

/** The start of a list of titles, and how many it has in [total]: an estimate until [titles] holds them all. */
data class TitleList(
    val titles: List<TitleSummary>,
    val total: Int,
)
