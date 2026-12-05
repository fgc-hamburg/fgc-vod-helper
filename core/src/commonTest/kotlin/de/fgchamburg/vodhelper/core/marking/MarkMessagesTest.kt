package de.fgchamburg.vodhelper.core.marking

import kotlin.test.Test
import kotlin.test.assertEquals

class MarkMessagesTest {
    private val block = MatchBlock(index = 1, vodIndex = 0, startMillis = 754_000, endMillis = 1_200_000)

    @Test
    fun `a list row shows number, vod, start, end and length`() {
        assertEquals("Match 2 · VOD 1", MarkMessages.title(block))
        assertEquals("0:12:34.000 – 0:20:00.000", MarkMessages.span(block))
        assertEquals("Length 0:07:26.000", MarkMessages.length(block))
    }

    @Test
    fun `the pending start says where it is`() {
        assertEquals(
            "Start set at 1:02:03.004. Now go to where the match ends and press Match end.",
            MarkMessages.pendingStart(3_723_004),
        )
    }

    @Test
    fun `an unreadable keyframe list names the vod`() {
        assertEquals(
            "Can't find where VOD 2 can be cut. Download it again, or check the video tools in Settings.",
            MarkMessages.cutPointsUnreadable(1),
        )
    }
}
