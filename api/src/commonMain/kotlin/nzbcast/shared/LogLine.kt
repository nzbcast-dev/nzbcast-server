package nzbcast.shared

import kotlinx.serialization.Serializable

/** One line of an app's log. [seq] grows with each line, for asking only for newer ones; [time] is "HH:mm:ss". */
@Serializable
data class LogLine(
    val seq: Long,
    val time: String,
    val text: String,
)
