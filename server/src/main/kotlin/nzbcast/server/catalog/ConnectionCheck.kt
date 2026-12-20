package nzbcast.server.catalog

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException

/** Result of checking credentials and reachability against a metadata service. */
sealed interface ConnectionCheck {
    val message: String
    val detail: String?
}

internal suspend fun HttpResponse.bodyAsTextSafe(): String = try {
    bodyAsText()
} catch (exception: CancellationException) {
    throw exception
} catch (_: Exception) {
    ""
}
