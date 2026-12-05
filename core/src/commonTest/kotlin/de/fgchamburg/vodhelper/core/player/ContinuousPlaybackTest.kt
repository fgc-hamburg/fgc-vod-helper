package de.fgchamburg.vodhelper.core.player

import kotlin.test.Test
import kotlin.test.assertEquals

class ContinuousPlaybackTest {
    private val timeline = Timeline(
        listOf(
            TimelineVod("a", "vods/a.mp4", 10_000, FrameRate(60, 1)),
            TimelineVod("b", "vods/b.mp4", 40_000, FrameRate(30, 1)),
            TimelineVod("c", "vods/c.mp4", 6_000, FrameRate(30, 1)),
        ),
    )
    private val player = FakeVodPlayer()
    private val playback = ContinuousPlayback(timeline, { "/p/$it" }, player)

    /** Started, then playing VOD 0 with the player caught up at [offset]; calls cleared. */
    private fun playingAt(offset: Long) {
        playback.start()
        playback.seekTo(offset)
        playback.play()
        player.timeMillis = offset
        playback.tick()
        player.calls.clear()
    }

    @Test
    fun `start opens vod 0 paused`() {
        playback.start()
        assertEquals(listOf("open /p/vods/a.mp4 0 paused"), player.calls)
        assertEquals(PlaybackState(0, false), playback.state)
    }

    @Test
    fun `seek inside the open vod seeks the player`() {
        playback.start()
        player.calls.clear()
        playback.seekTo(1_500)
        assertEquals(listOf("seek 1500"), player.calls)
        assertEquals(PlaybackState(1_500, false), playback.state)
    }

    @Test
    fun `seek into another vod opens it and stays paused`() {
        playback.start()
        player.calls.clear()
        playback.seekTo(12_000)
        playback.seekTo(13_000)
        assertEquals(listOf("open /p/vods/b.mp4 2000 paused", "seek 3000"), player.calls)
        assertEquals(PlaybackState(13_000, false), playback.state)
    }

    @Test
    fun `seek into another vod keeps playing`() {
        playingAt(1_000)
        playback.seekTo(51_000)
        assertEquals(listOf("open /p/vods/c.mp4 1000 play"), player.calls)
        assertEquals(PlaybackState(51_000, true), playback.state)
    }

    @Test
    fun `seek into an ended vod reopens it`() {
        playingAt(9_900)
        playback.pause()
        player.ended = true
        player.calls.clear()
        playback.seekTo(5_000)
        assertEquals(listOf("open /p/vods/a.mp4 5000 paused"), player.calls)
    }

    @Test
    fun `playing follows the player's time offset by the vod's start`() {
        playback.start()
        playback.seekTo(20_000)
        playback.play()
        assertEquals(PlaybackState(20_000, true), playback.state)
        player.timeMillis = 10_000
        playback.tick()
        assertEquals(20_000, playback.state.positionMillis)
        player.timeMillis = 10_400
        playback.tick()
        assertEquals(PlaybackState(20_400, true), playback.state)
    }

    @Test
    fun `an unknown player time keeps the position`() {
        playingAt(3_000)
        player.timeMillis = null
        playback.tick()
        assertEquals(3_000, playback.state.positionMillis)
    }

    @Test
    fun `tick while paused does nothing`() {
        playback.start()
        player.timeMillis = 4_000
        playback.tick()
        assertEquals(PlaybackState(0, false), playback.state)
    }

    @Test
    fun `a stale time right after a seek is ignored, then followed once close`() {
        playingAt(1_000)
        playback.seekTo(8_000)
        player.timeMillis = 1_033
        playback.tick()
        assertEquals(8_000, playback.state.positionMillis)
        player.timeMillis = 6_499
        playback.tick()
        assertEquals(8_000, playback.state.positionMillis)
        player.timeMillis = 6_500
        playback.tick()
        assertEquals(6_500, playback.state.positionMillis)
        player.timeMillis = 1_000
        playback.tick()
        assertEquals(1_000, playback.state.positionMillis)
    }

    @Test
    fun `gives up waiting after 30 ticks`() {
        playingAt(1_000)
        playback.seekTo(8_000)
        player.timeMillis = 2_000
        repeat(29) { playback.tick() }
        assertEquals(8_000, playback.state.positionMillis)
        playback.tick()
        assertEquals(2_000, playback.state.positionMillis)
    }

    @Test
    fun `a time past the vod's end is clamped to it`() {
        playingAt(1_000)
        player.timeMillis = 10_300
        playback.tick()
        assertEquals(10_000, playback.state.positionMillis)
    }

    @Test
    fun `when a vod ends playback moves on to the next`() {
        playingAt(9_990)
        player.ended = true
        playback.tick()
        assertEquals(listOf("open /p/vods/b.mp4 0 play"), player.calls)
        assertEquals(PlaybackState(10_000, true), playback.state)
        // The old file's time is stale until the new one reports.
        playback.tick()
        assertEquals(10_000, playback.state.positionMillis)
        player.timeMillis = 200
        playback.tick()
        assertEquals(10_200, playback.state.positionMillis)
    }

    @Test
    fun `stops at the end of the last vod`() {
        playingAt(1_000)
        playback.seekTo(55_000)
        player.timeMillis = 5_200
        playback.tick()
        assertEquals(55_200, playback.state.positionMillis)
        player.calls.clear()
        player.ended = true
        playback.tick()
        assertEquals(emptyList(), player.calls)
        assertEquals(PlaybackState(56_000, false), playback.state)
        playback.tick()
        assertEquals(PlaybackState(56_000, false), playback.state)
    }

    @Test
    fun `play at the end starts over from 0`() {
        playingAt(1_000)
        playback.seekTo(55_000)
        player.ended = true
        playback.tick()
        player.calls.clear()
        playback.play()
        assertEquals(listOf("open /p/vods/a.mp4 0 paused", "play"), player.calls)
        assertEquals(PlaybackState(0, true), playback.state)
    }

    @Test
    fun `play after the open vod ended reopens it at the position`() {
        playingAt(9_000)
        playback.pause()
        player.ended = true
        player.calls.clear()
        playback.play()
        assertEquals(listOf("open /p/vods/a.mp4 9000 play"), player.calls)
        assertEquals(PlaybackState(9_000, true), playback.state)
    }

    @Test
    fun `play, pause and toggle`() {
        playback.start()
        player.calls.clear()
        playback.togglePlay()
        assertEquals(PlaybackState(0, true), playback.state)
        player.timeMillis = 1_000
        playback.tick()
        player.timeMillis = 1_020
        playback.togglePlay()
        // Paused on the start of the frame on screen (60 fps: frame 61 starts at 1_016.67), shown again by a seek.
        assertEquals(PlaybackState(1_017, false), playback.state)
        playback.pause()
        playback.play()
        playback.play()
        assertEquals(listOf("play", "pause", "seek 1017", "play"), player.calls)
    }

    @Test
    fun `jump +30 s across a boundary opens the next vod at the right offset`() {
        playingAt(5_000)
        playback.jump(30_000)
        assertEquals(listOf("open /p/vods/b.mp4 25000 play"), player.calls)
        assertEquals(PlaybackState(35_000, true), playback.state)
    }

    @Test
    fun `jump back 5 s inside a vod`() {
        playingAt(7_000)
        playback.jump(-5_000)
        assertEquals(listOf("seek 2000"), player.calls)
        assertEquals(PlaybackState(2_000, true), playback.state)
    }

    @Test
    fun `jump past the end clamps and pauses`() {
        playingAt(5_000)
        playback.seekTo(50_000)
        player.calls.clear()
        playback.jump(30_000)
        assertEquals(listOf("pause", "seek 6000"), player.calls)
        assertEquals(PlaybackState(56_000, false), playback.state)
    }

    @Test
    fun `jump below 0 clamps to 0`() {
        playingAt(3_000)
        playback.jump(-5_000)
        assertEquals(listOf("seek 0"), player.calls)
        assertEquals(PlaybackState(0, true), playback.state)
    }

    @Test
    fun `nextFrame while playing pauses and steps from the player's time`() {
        playingAt(1_000)
        player.timeMillis = 1_016
        playback.nextFrame()
        // 60 fps: frame 61 starts at 1_016.67, so frame 60 is on screen at 1_016; the step shows frame 61 from 1_017.
        assertEquals(listOf("pause", "seek 1017"), player.calls)
        assertEquals(PlaybackState(1_017, false), playback.state)
    }

    @Test
    fun `previousFrame steps back inside a vod`() {
        playback.start()
        playback.seekTo(10_034)
        player.calls.clear()
        playback.previousFrame()
        assertEquals(listOf("seek 0"), player.calls)
        assertEquals(PlaybackState(10_000, false), playback.state)
    }

    @Test
    fun `previousFrame at the start of vod 2 goes to the last frame of vod 1`() {
        playback.start()
        playback.seekTo(10_000)
        player.calls.clear()
        playback.previousFrame()
        assertEquals(listOf("open /p/vods/a.mp4 9984 paused"), player.calls)
        assertEquals(PlaybackState(9_984, false), playback.state)
    }
}
