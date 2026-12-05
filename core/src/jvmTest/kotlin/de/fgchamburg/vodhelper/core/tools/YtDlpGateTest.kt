package de.fgchamburg.vodhelper.core.tools

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class YtDlpGateTest {
    @Test
    fun `an update is refused during a download and allowed after it`() {
        val gate = YtDlpGate()
        assertTrue(gate.tryStartDownload())
        assertTrue(gate.downloading)
        assertFalse(gate.tryStartUpdate())

        gate.endDownload()

        assertFalse(gate.downloading)
        assertTrue(gate.tryStartUpdate())
    }

    @Test
    fun `a download is refused during an update`() {
        val gate = YtDlpGate()
        assertTrue(gate.tryStartUpdate())
        assertFalse(gate.tryStartDownload())
        assertFalse(gate.downloading)
        assertFalse(gate.tryStartUpdate())

        gate.endUpdate()

        assertTrue(gate.tryStartDownload())
    }

    @Test
    fun `two downloads at once are fine`() {
        val gate = YtDlpGate()
        assertTrue(gate.tryStartDownload())
        assertTrue(gate.tryStartDownload())

        gate.endDownload()
        assertTrue(gate.downloading)
        assertFalse(gate.tryStartUpdate())

        gate.endDownload()
        assertTrue(gate.tryStartUpdate())
    }
}
