package nzbcast.server

/** External service labels used in [nzbcast.api.Outcome.Unavailable] responses. */
internal object UpstreamService {
    const val TMDB = "TMDB"
    const val INDEXER = "Indexer"
    const val USENET = "Usenet"
}
