package de.fgchamburg.vodhelper.core.youtube

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** [SignInSecrets] from the system's secure random source. Sign-in only; nothing here affects exports. */
object SecureSignInSecrets : SignInSecrets {
    private val random = SecureRandom()
    private val base64 = Base64.getUrlEncoder().withoutPadding()

    /** 32 random bytes → 43 characters, the RFC 7636 minimum length. */
    override fun codeVerifier(): String = randomString(32)

    override fun codeChallenge(verifier: String): String =
        base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    override fun state(): String = randomString(16)

    private fun randomString(bytes: Int): String = base64.encodeToString(ByteArray(bytes).also(random::nextBytes))
}
