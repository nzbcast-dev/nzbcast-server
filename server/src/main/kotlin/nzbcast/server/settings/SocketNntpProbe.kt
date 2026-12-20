package nzbcast.server.settings

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import nzbcast.server.logs.redactedMessage
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Connects to an NNTP server over plain TCP or TLS, reads its greeting, and checks optional AUTHINFO credentials. */
class SocketNntpProbe(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val timeout: Duration = DEFAULT_TIMEOUT,
) : NntpProbe {
    private val timeoutMilliseconds: Int = timeout.inWholeMilliseconds.toInt().coerceAtLeast(1)

    override suspend fun test(
        host: String,
        port: Int,
        tls: Boolean,
        username: String?,
        password: String?,
    ): TestResult {
        val trimmedHost = host.trim()
        if (trimmedHost.isEmpty() || !trimmedHost.isValidHostOrIp()) {
            return TestResult.failed(message = "Enter a valid hostname or IP without a port or scheme.")
        }
        if (port !in MIN_PORT..MAX_PORT) {
            return TestResult.failed(message = "Port must be a whole number from $MIN_PORT to $MAX_PORT.")
        }
        if (username.hasLineBreak() || password.hasLineBreak()) {
            return TestResult.failed(message = "Username and password must not contain line breaks.")
        }

        val cleanUsername = username?.clean()?.takeIf { it.isNotEmpty() }
        val cleanPassword = password?.clean()?.takeIf { it.isNotEmpty() }
        val startNanos = System.nanoTime()
        val activeSocket = AtomicReference<Socket?>(null)

        return try {
            withTimeout(timeout) {
                val handle = coroutineContext.job.invokeOnCompletion { cause ->
                    if (cause != null) runCatching { activeSocket.getAndSet(null)?.close() }
                }
                try {
                    withContext(ioDispatcher) {
                        probeBlocking(
                            host = trimmedHost,
                            port = port,
                            tls = tls,
                            username = cleanUsername,
                            password = cleanPassword,
                            activeSocket = activeSocket,
                            startNanos = startNanos,
                        )
                    }
                } finally {
                    handle.dispose()
                    runCatching { activeSocket.getAndSet(null)?.close() }
                }
            }
        } catch (_: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            runCatching { activeSocket.getAndSet(null)?.close() }
            TestResult.failed(
                message = "Timed out connecting to $trimmedHost:$port.",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        }
    }

    private fun probeBlocking(
        host: String,
        port: Int,
        tls: Boolean,
        username: String?,
        password: String?,
        activeSocket: AtomicReference<Socket?>,
        startNanos: Long,
    ): TestResult {
        var socket: Socket? = null
        return try {
            val rawSocket = Socket()
            socket = rawSocket
            activeSocket.set(rawSocket)
            rawSocket.soTimeout = timeoutMilliseconds
            rawSocket.connect(
                InetSocketAddress(
                    host,
                    port,
                ),
                timeoutMilliseconds,
            )

            if (tls) {
                val factory = SSLContext.getDefault().socketFactory as SSLSocketFactory
                val tlsSocket = factory.createSocket(
                    rawSocket,
                    host,
                    port,
                    true,
                ) as SSLSocket
                socket = tlsSocket
                activeSocket.set(tlsSocket)
                tlsSocket.soTimeout = timeoutMilliseconds
                tlsSocket.sslParameters = tlsSocket.sslParameters.apply {
                    endpointIdentificationAlgorithm = TLS_ENDPOINT_IDENTIFICATION_ALGORITHM
                }
                tlsSocket.startHandshake()
            }

            val reader = BufferedReader(
                InputStreamReader(
                    socket.getInputStream(),
                    Charsets.UTF_8,
                ),
            )
            val writer = BufferedWriter(
                OutputStreamWriter(
                    socket.getOutputStream(),
                    Charsets.UTF_8,
                ),
            )

            val greeting = reader.readLine()
                ?: return TestResult.failed(
                    message = "NNTP server closed the connection before sending a greeting.",
                    latencyMilliseconds = startNanos.elapsedMilliseconds(),
                )
            val greetingCode = greeting.code()
            if (greetingCode != CODE_GREETING_POSTING_OK && greetingCode != CODE_GREETING_NO_POSTING) {
                return TestResult.failed(
                    message = "Unexpected NNTP greeting: ${greeting.sanitizeSecrets(password)}",
                    latencyMilliseconds = startNanos.elapsedMilliseconds(),
                )
            }

            if (username != null) {
                val authFailure = authenticate(
                    reader = reader,
                    writer = writer,
                    username = username,
                    password = password,
                    startNanos = startNanos,
                )
                if (authFailure != null) {
                    writer.sendQuit()
                    return authFailure
                }
            }

            writer.sendQuit()
            val mode = if (tls) MODE_TLS else MODE_PLAIN
            val summary = if (username != null) {
                "Connected ($mode) and authenticated."
            } else {
                "Connected ($mode)."
            }
            TestResult.passed(
                message = summary,
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        } catch (_: SocketTimeoutException) {
            TestResult.failed(
                message = "Timed out connecting to $host:$port.",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        } catch (exception: SSLException) {
            TestResult.failed(
                message = "TLS handshake failed: ${exception.redactedMessage().sanitizeSecrets(password)}",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        } catch (exception: IOException) {
            TestResult.failed(
                message = "Connection failed: ${exception.redactedMessage().sanitizeSecrets(password)}",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        } finally {
            activeSocket.compareAndSet(
                socket,
                null,
            )
            runCatching { socket?.close() }
        }
    }

    private fun authenticate(
        reader: BufferedReader,
        writer: BufferedWriter,
        username: String,
        password: String?,
        startNanos: Long,
    ): TestResult? {
        writer.sendLine("$COMMAND_AUTHINFO_USER$username")
        val usernameResponse = reader.readLine()
            ?: return TestResult.failed(
                message = "NNTP server closed the connection during authentication.",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        val usernameCode = usernameResponse.code()
        if (usernameCode == CODE_AUTH_ACCEPTED) return null
        if (usernameCode != CODE_PASSWORD_REQUIRED) {
            return TestResult.failed(
                message = "NNTP authentication failed: ${usernameResponse.sanitizeSecrets(password)}",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        }
        if (password.isNullOrBlank()) {
            return TestResult.failed(
                message = "Server requested a password, but none was provided.",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        }
        writer.sendLine("$COMMAND_AUTHINFO_PASS$password")
        val passwordResponse = reader.readLine()
            ?: return TestResult.failed(
                message = "NNTP server closed the connection during password check.",
                latencyMilliseconds = startNanos.elapsedMilliseconds(),
            )
        if (passwordResponse.code() == CODE_AUTH_ACCEPTED) return null
        return TestResult.failed(
            message = "NNTP authentication failed: ${passwordResponse.sanitizeSecrets(password)}",
            latencyMilliseconds = startNanos.elapsedMilliseconds(),
        )
    }

    private fun BufferedWriter.sendLine(command: String) {
        write(command)
        write(CRLF)
        flush()
    }

    private fun BufferedWriter.sendQuit() {
        runCatching { sendLine(COMMAND_QUIT) }
    }

    private fun String.code(): Int? = trimStart().take(NNTP_CODE_LENGTH).toIntOrNull()

    companion object {
        val DEFAULT_TIMEOUT: Duration = 8.seconds
        private const val TLS_ENDPOINT_IDENTIFICATION_ALGORITHM = "HTTPS"
        private const val MODE_TLS = "TLS"
        private const val MODE_PLAIN = "plain"
        private const val COMMAND_AUTHINFO_USER = "AUTHINFO USER "
        private const val COMMAND_AUTHINFO_PASS = "AUTHINFO PASS "
        private const val COMMAND_QUIT = "QUIT"
        private const val CRLF = "\r\n"
        private const val CODE_GREETING_POSTING_OK = 200
        private const val CODE_GREETING_NO_POSTING = 201
        private const val CODE_AUTH_ACCEPTED = 281
        private const val CODE_PASSWORD_REQUIRED = 381
        private const val NNTP_CODE_LENGTH = 3
    }
}
