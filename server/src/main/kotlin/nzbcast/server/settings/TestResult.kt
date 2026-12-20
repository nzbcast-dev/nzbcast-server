package nzbcast.server.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Outcome of a live connection or credential test requested from the settings page. */
@Serializable
data class TestResult(
    val ok: Boolean,
    val message: String,
    @SerialName("latencyMs")
    val latencyMilliseconds: Long? = null,
    val detail: String? = null,
) {
    companion object {
        fun passed(
            message: String,
            latencyMilliseconds: Long? = null,
            detail: String? = null,
        ): TestResult = TestResult(
            ok = true,
            message = message,
            latencyMilliseconds = latencyMilliseconds,
            detail = detail,
        )

        fun failed(
            message: String,
            latencyMilliseconds: Long? = null,
            detail: String? = null,
        ): TestResult = TestResult(
            ok = false,
            message = message,
            latencyMilliseconds = latencyMilliseconds,
            detail = detail,
        )
    }
}
