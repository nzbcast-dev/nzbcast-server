package nzbcast.api

/** What the server returns instead of throwing, so no upstream exception reaches a route or a frontend. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>

    data class Unavailable(
        val service: String,
        val reason: String,
    ) : Outcome<Nothing>
}
