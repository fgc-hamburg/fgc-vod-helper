package de.fgchamburg.vodhelper.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FrameRateTest {
    @Test
    fun `60 fps frames`() {
        val rate = FrameRate(60, 1)
        assertEquals(0, rate.frameStart(0))
        assertEquals(16, rate.frameStart(1))
        assertEquals(50, rate.frameStart(3))
        assertEquals(0, rate.frameAt(0))
        assertEquals(0, rate.frameAt(15))
        assertEquals(1, rate.frameAt(16))
        assertEquals(2, rate.frameAt(49))
        assertEquals(3, rate.frameAt(50))
    }

    @Test
    fun `29_97 fps frames`() {
        val rate = FrameRate(30000, 1001)
        assertEquals(33, rate.frameStart(1))
        assertEquals(66, rate.frameStart(2))
        assertEquals(33366, rate.frameStart(1000))
        assertEquals(1, rate.frameAt(33))
        assertEquals(1000, rate.frameAt(33366))
        assertEquals(999, rate.frameAt(33365))
    }

    @Test
    fun `seeking to a frame's start shows that frame`() {
        val rates = listOf(FrameRate(24, 1), FrameRate(25, 1), FrameRate(30000, 1001), FrameRate(60, 1), FrameRate(120, 1))
        for (rate in rates) {
            for (k in 0L..5000L) {
                assertEquals(k, rate.frameAt(rate.frameStart(k)), "$rate frame $k")
            }
        }
    }

    @Test
    fun `parses ffprobe rates`() {
        assertEquals(FrameRate(60, 1), FrameRate.parse("60/1"))
        assertEquals(FrameRate(30000, 1001), FrameRate.parse("30000/1001"))
    }

    @Test
    fun `rejects rates it can't use`() {
        assertNull(FrameRate.parse("0/0"))
        assertNull(FrameRate.parse("60/0"))
        assertNull(FrameRate.parse("0/1"))
        assertNull(FrameRate.parse("abc"))
        assertNull(FrameRate.parse("60"))
        assertNull(FrameRate.parse("-60/1"))
        assertNull(FrameRate.parse("60/-1"))
        assertNull(FrameRate.parse(""))
    }

    @Test
    fun `default is 30 fps`() {
        assertEquals(FrameRate(30, 1), FrameRate.DEFAULT)
    }
}
