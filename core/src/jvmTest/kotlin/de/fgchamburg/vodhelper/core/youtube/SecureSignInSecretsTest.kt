package de.fgchamburg.vodhelper.core.youtube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SecureSignInSecretsTest {
    @Test
    fun `code challenge matches the rfc 7636 example`() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            SecureSignInSecrets.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun `verifier is long enough and url safe, and differs each time`() {
        val verifier = SecureSignInSecrets.codeVerifier()
        assertTrue(verifier.length in 43..128)
        assertTrue(verifier.all { it.isLetterOrDigit() || it in "-._~" })
        assertNotEquals(verifier, SecureSignInSecrets.codeVerifier())
        assertNotEquals(SecureSignInSecrets.state(), SecureSignInSecrets.state())
    }
}
