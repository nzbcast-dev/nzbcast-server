package nzbcast.server

import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Who may use the server: whoever knows [password]. Until one is set (null) nobody may, and the settings page asks
 * for one. A signed-in app gets a token signed with this install's [secret], so nothing is stored: a restart keeps
 * apps signed in, a new password signs them all out, and a token cannot be made from the password alone.
 */
class Access(
    private val password: String?,
    private val secret: ByteArray,
) {
    // ponytail: one lock for everyone, so a guesser also slows other sign-ins; per address if that hurts.
    private val guesses = Mutex()

    val isPasswordSet: Boolean get() = password != null

    /** A token for an app that gave the right password; null when it is wrong or none is set yet. */
    suspend fun signIn(password: String): String? {
        val current = this.password ?: return null
        return if (isRight(password)) tokenFor(current) else null
    }

    /** True when [token] came from [signIn] with the current password. */
    fun isSignedIn(token: String?): Boolean {
        val current = password ?: return false
        return token?.matches(tokenFor(current)) == true
    }

    /** True when an `Authorization: Basic ...` header [header] carries the password; any user name. */
    suspend fun acceptsBasicLogin(header: String?): Boolean {
        if (password == null) return false
        val encoded = header?.removePrefix("Basic ")?.takeIf { it != header } ?: return false
        val credentials = runCatching { Base64.getDecoder().decode(encoded.trim()).decodeToString() }.getOrNull()
        return isRight(credentials?.substringAfter(':', missingDelimiterValue = "") ?: return false)
    }

    /**
     * Whether [guess] is the password. A wrong one holds the lock for [WRONG_GUESS_DELAY], so guesses go one at a
     * time, at most one a second, however many come at once.
     */
    private suspend fun isRight(guess: String): Boolean = guesses.withLock {
        val right = password != null && guess.matches(password)
        if (!right) delay(WRONG_GUESS_DELAY)
        right
    }

    private fun tokenFor(password: String): String {
        val mac = Mac.getInstance(TOKEN_ALGORITHM)
        mac.init(SecretKeySpec(secret, TOKEN_ALGORITHM))
        return mac.doFinal("nzbcast-token:$password".toByteArray()).toHexString()
    }

    /** Compared in constant time, so the time a wrong guess takes says nothing about how close it was. */
    private fun String.matches(other: String): Boolean =
        MessageDigest.isEqual(toByteArray(), other.toByteArray())

    private companion object {
        const val TOKEN_ALGORITHM = "HmacSHA256"
        val WRONG_GUESS_DELAY = 1.seconds
    }
}

private const val SECRET_BYTES = 32

/**
 * This install's secret for signing tokens, from [file]; a new random one, saved readable by the server's user only,
 * when there is none yet.
 */
fun readOrCreateSecret(file: Path): ByteArray {
    if (file.exists() && file.fileSize() >= SECRET_BYTES) return file.readBytes()
    // A file cut short, as by a crash while writing it, is replaced.
    file.deleteIfExists()
    createOwnerOnlyFile(file)
    val secret = ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes)
    file.writeBytes(secret)
    return secret
}
