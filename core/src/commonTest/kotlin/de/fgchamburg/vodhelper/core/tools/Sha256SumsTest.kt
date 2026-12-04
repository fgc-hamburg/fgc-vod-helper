package de.fgchamburg.vodhelper.core.tools

import kotlin.test.Test
import kotlin.test.assertEquals

class Sha256SumsTest {
    @Test
    fun `reads yt-dlp's checksum file`() {
        // Lines from the 2026.10.26 release's SHA2-256SUMS.
        val text = """
            e51e69e89489f199530f13d32a4342da3ddb2cf34842f364603a066db05afbf3  yt-dlp
            20d98fa608998eff87d1d35a6e9fb65e4b874639a6cc89addc19da3becde3ef1  yt-dlp_macos.zip
            fd51b212cf8380c7a52ee08c0d6be7f3c59b2f2c832eaf7b45acfae6eab57419  yt-dlp_win.zip
        """.trimIndent() + "\n"

        assertEquals(
            mapOf(
                "yt-dlp" to "e51e69e89489f199530f13d32a4342da3ddb2cf34842f364603a066db05afbf3",
                "yt-dlp_macos.zip" to "20d98fa608998eff87d1d35a6e9fb65e4b874639a6cc89addc19da3becde3ef1",
                "yt-dlp_win.zip" to "fd51b212cf8380c7a52ee08c0d6be7f3c59b2f2c832eaf7b45acfae6eab57419",
            ),
            Sha256Sums.parse(text),
        )
    }

    @Test
    fun `binary marker, upper case and windows line ends`() {
        val hash = "20D98FA608998EFF87D1D35A6E9FB65E4B874639A6CC89ADDC19DA3BECDE3EF1"
        assertEquals(mapOf("yt-dlp_macos.zip" to hash.lowercase()), Sha256Sums.parse("$hash *yt-dlp_macos.zip\r\n"))
    }

    @Test
    fun `ignores lines that aren't checksums`() {
        assertEquals(emptyMap(), Sha256Sums.parse("<html>Not found</html>\nabc  yt-dlp_macos.zip\n\n"))
    }
}
