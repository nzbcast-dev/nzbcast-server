package nzbcast.server

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccessTest {
    private val secret = ByteArray(32) { it.toByte() }
    private val access = access("secret")

    @Test
    fun `the right password signs in and its token is accepted`() = runTest {
        val token = assertNotNull(access.signIn("secret"))
        assertTrue(access.isSignedIn(token))
    }

    @Test
    fun `a wrong password or token is refused`() = runTest {
        assertNull(access.signIn("guess"))
        assertFalse(access.isSignedIn("guess"))
        assertFalse(access.isSignedIn(null))
    }

    @Test
    fun `a new password signs out tokens from the old one`() = runTest {
        val token = access("old").signIn("old")
        assertFalse(access("new").isSignedIn(token))
    }

    @Test
    fun `until a password is set nobody gets in`() = runTest {
        val unset = access(null)
        assertNull(unset.signIn(""))
        assertFalse(unset.isSignedIn(null))
        assertFalse(unset.isSignedIn(access(null).signIn("anything")))
        assertFalse(unset.acceptsBasicLogin(null))
        assertFalse(unset.acceptsBasicLogin(basic("anyone:")))
    }

    @Test
    fun `a basic login takes any user name with the password`() = runTest {
        assertTrue(access.acceptsBasicLogin(basic("anyone:secret")))
        assertTrue(access.acceptsBasicLogin(basic(":secret")))
        assertFalse(access.acceptsBasicLogin(basic("anyone:guess")))
        assertFalse(access.acceptsBasicLogin(basic("secret")))
        assertFalse(access.acceptsBasicLogin("Bearer secret"))
        assertFalse(access.acceptsBasicLogin(null))
    }

    @Test
    fun `tokens survive a restart`() = runTest {
        assertEquals(access("secret").signIn("secret"), access.signIn("secret"))
    }

    @Test
    fun `wrong guesses made at once are answered one a second`() = runTest {
        val answers = List(3) { async { access.signIn("guess") } }.awaitAll()
        assertEquals(listOf(null, null, null), answers)
        assertEquals(3_000, currentTime)
    }

    @Test
    fun `a token from another install with the same password is refused`() = runTest {
        val token = access.signIn("secret")
        val otherInstall = Access(
            password = "secret",
            secret = ByteArray(32) { 7 },
        )
        assertFalse(otherInstall.isSignedIn(token))
    }

    @Test
    fun `the secret is made readable by its owner only and read back after a restart`() = runTest {
        val file = createTempDirectory().resolve("data/secret.key")
        val first = readOrCreateSecret(file)
        if (isPosix(file)) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
        }
        assertContentEquals(first, readOrCreateSecret(file))
    }

    private fun access(password: String?) = Access(
        password = password,
        secret = secret,
    )

    private fun basic(credentials: String) = "Basic " + Base64.getEncoder().encodeToString(credentials.toByteArray())
}
