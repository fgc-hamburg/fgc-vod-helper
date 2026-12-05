package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.Vod
import kotlin.test.Test
import kotlin.test.assertEquals

class DiskEstimateTest {
    private val hour = 3_600_000L
    private val gb = 1_000_000_000L

    private fun vod(id: String, lengthMillis: Long) = Vod(id, "VOD $id", "2026-11-14T13:00:05Z", lengthMillis)

    @Test
    fun `about 3 GB per hour`() {
        assertEquals(3_000_000_000, DiskEstimate.bytesFor(hour))
        assertEquals(0, DiskEstimate.bytesFor(0))
        assertEquals(300_000_000_000, DiskEstimate.bytesFor(100 * hour))
    }

    @Test
    fun `needed counts what's left of each vod plus room for the largest one`() {
        val vods = listOf(vod("a", hour), vod("b", 2 * hour))
        val partial = mapOf("b" to gb)
        assertEquals(14 * gb, DiskEstimate.needed(vods) { partial[it] ?: 0 })
    }

    @Test
    fun `a partial file larger than the estimate counts as nothing left`() {
        assertEquals(3 * gb, DiskEstimate.needed(listOf(vod("a", hour))) { 5 * gb })
    }

    @Test
    fun `nothing to download needs nothing`() {
        assertEquals(0, DiskEstimate.needed(emptyList()) { 0 })
    }

    @Test
    fun `enough when needed fits exactly`() {
        assertEquals(DiskCheck.Enough, DiskEstimate.check(10, 10))
        assertEquals(DiskCheck.NotEnough(11, 10), DiskEstimate.check(11, 10))
    }
}
