package de.fgchamburg.vodhelper.core.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YtDlpVersionsTest {
    @Test
    fun `later date is newer`() {
        assertTrue(YtDlpVersions.compare("2026.11.23", "2026.10.26") > 0)
        assertTrue(YtDlpVersions.compare("2026.10.26", "2026.11.23") < 0)
    }

    @Test
    fun `a same-day fix release is newer`() {
        assertTrue(YtDlpVersions.compare("2026.10.26.1", "2026.10.26") > 0)
        assertTrue(YtDlpVersions.compare("2026.10.26", "2026.10.26.1") < 0)
    }

    @Test
    fun `parts compare as numbers, not text`() {
        assertTrue(YtDlpVersions.compare("2026.10.26.9", "2026.10.26.10") < 0)
    }

    @Test
    fun `equal versions`() {
        assertEquals(0, YtDlpVersions.compare("2026.10.26", "2026.10.26"))
    }
}
