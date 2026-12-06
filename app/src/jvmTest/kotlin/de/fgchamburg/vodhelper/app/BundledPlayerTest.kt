package de.fgchamburg.vodhelper.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import de.fgchamburg.vodhelper.app.player.EditorSession
import de.fgchamburg.vodhelper.app.player.LibVlc
import de.fgchamburg.vodhelper.app.player.LibVlcPlayer
import de.fgchamburg.vodhelper.core.download.MediaProbe
import de.fgchamburg.vodhelper.core.player.FrameRate
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.player.TimelineVod
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.SystemProcessRunner
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.StateFlow

/**
 * Plays generated clips with the real bundled VLC engine. Skipped where nothing is bundled (e.g. Linux).
 * Runs in `bundledToolsTest` (part of `make check`) on the macOS and Windows CI runners.
 */
class BundledPlayerTest {
    private val dir: String? = System.getProperty("videotools.dir")

    private fun layout() = VideoToolsLayout(Path.of(dir!!), HostOs.current()!!)

    /** A [seconds]-long clip: test pattern with a frame counter, a tone, a keyframe every 10 frames. */
    private fun clip(layout: VideoToolsLayout, folder: Path, name: String, seconds: Int): String {
        val file = folder.resolve(name).toString()
        val made = SystemProcessRunner().run(
            listOf(
                layout.executable(VideoTool.FFMPEG).toString(), "-v", "error", "-y",
                "-f", "lavfi", "-i", "testsrc=size=320x180:rate=30",
                "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000",
                "-t", "$seconds", "-c:v", "mpeg4", "-q:v", "3", "-g", "10", "-c:a", "aac", "-ac", "2", file,
            ),
            60.seconds,
        )
        assertEquals(0, made.exitCode, made.output)
        return file
    }

    /** Headless CI has no sound device. */
    private fun player(layout: VideoToolsLayout) = LibVlcPlayer(LibVlc.load(layout), listOf("--aout=dummy"))

    private fun waitFor(what: String, timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val end = System.nanoTime() + timeoutMillis * 1_000_000
        while (!condition()) {
            if (System.nanoTime() > end) fail("Timed out waiting for: $what")
            Thread.sleep(20)
        }
    }

    private fun fingerprint(frames: StateFlow<ImageBitmap?>) =
        frames.value?.toAwtImage()?.let { it.getRGB(0, 0, it.width, it.height, null, 0, it.width).contentHashCode() } ?: 0

    /**
     * A fingerprint of the picture on screen once it has settled: the same for [SETTLED_MILLIS], polled until a
     * deadline, so a check never judges a frame the engine is still replacing.
     */
    private fun settledPicture(frames: StateFlow<ImageBitmap?>): Int {
        fun read() = fingerprint(frames)
        var last = read()
        var since = System.nanoTime()
        waitFor("the picture to settle") {
            val now = read()
            if (now != last) {
                last = now
                since = System.nanoTime()
            }
            System.nanoTime() - since > SETTLED_MILLIS * 1_000_000
        }
        return last
    }

    /** Polls until the picture on screen [matches], or fails at the deadline: a paused jump's picture can come late. */
    private fun awaitPicture(frames: StateFlow<ImageBitmap?>, what: String, matches: (Int) -> Boolean) =
        waitFor(what) { matches(fingerprint(frames)) }

    /** A paused jump, done once the engine's time is there (the picture may still follow). */
    private fun seek(player: LibVlcPlayer, offsetMillis: Long) {
        player.seek(offsetMillis)
        waitFor("the jump to $offsetMillis ms") { (player.timeMillis ?: -1) in offsetMillis - 40..offsetMillis + 40 }
    }

    private fun picture(player: LibVlcPlayer) = settledPicture(player.frames)
    private fun picture(session: EditorSession) = settledPicture(session.frames)

    @Test
    fun `plays two clips back to back`() {
        if (dir == null) return
        val layout = layout()
        val folder = Files.createTempDirectory("bundled-player")
        val first = clip(layout, folder, "a.mp4", 2)
        val second = clip(layout, folder, "b.mp4", 2)
        val player = player(layout)
        try {
            player.open(first, 0, play = true)
            waitFor("first clip to end") { player.ended }
            val framesOfFirst = player.frameCount
            assertTrue(framesOfFirst >= 30, "only $framesOfFirst frames of a 2 s, 30 fps clip were shown")

            val ended = System.nanoTime()
            player.open(second, 0, play = true)
            waitFor("a frame of the second clip") { player.frameCount > framesOfFirst }
            val gapMillis = (System.nanoTime() - ended) / 1_000_000
            println("Handoff: first frame of the next clip after $gapMillis ms")
            assertTrue(gapMillis < 1_000, "handoff took $gapMillis ms")
            assertTrue(!player.ended)
            waitFor("the second clip's time to move") { (player.timeMillis ?: 0) > 500 }
        } finally {
            player.release()
        }
    }

    @Test
    fun `seeks and steps frames while paused`() {
        if (dir == null) return
        val layout = layout()
        val folder = Files.createTempDirectory("bundled-player")
        val file = clip(layout, folder, "a.mp4", 3)
        val player = player(layout)
        try {
            player.open(file, 1_500, play = false)
            waitFor("the paused picture at 1.5 s") { player.frameCount > 0 && (player.timeMillis ?: 0) in 1_300..1_700 }
            val opened = player.timeMillis!!
            val still = picture(player)
            Thread.sleep(500)
            assertEquals(still, picture(player), "the picture changed while paused")
            assertEquals(opened, player.timeMillis, "the time moved while paused")

            // One frame forward (30 fps), then back: the picture changes, then comes back.
            // Opening paused at 1.5 s showed that frame, not the file's first one.
            seek(player, 1_500)
            awaitPicture(player.frames, "a jump to 1.5 s to show the same picture as opening paused there") { it == still }
            // Frame 45 starts at 1_500; frame 46 at 1_533.33, so the step must go to 1_534: VLC sent to 1_533 still shows frame 45.
            seek(player, FrameRate(30, 1).frameStart(46))
            awaitPicture(player.frames, "a frame forward to show another picture") { it != still }
            seek(player, 1_500)
            awaitPicture(player.frames, "a frame back to show the earlier picture again") { it == still }

            player.seek(2_500)
            waitFor("the seek to 2.5 s") { (player.timeMillis ?: 0) in 2_300..2_700 }

            player.play()
            waitFor("the clip to end") { player.ended }
        } finally {
            player.release()
        }
    }

    /** ffprobe's length of [file], as the download step records it. */
    private fun durationMillis(layout: VideoToolsLayout, file: String): Long {
        val lines = mutableListOf<String>()
        SystemProcessRunner().stream(MediaProbe.infoCommand(layout.executable(VideoTool.FFPROBE).toString(), file)) { lines += it }
        return assertNotNull(MediaProbe.parseInfo(lines.joinToString("\n"))).durationMillis
    }

    @Test
    fun `the editor plays across the boundary, seeks and steps frames`() {
        if (dir == null) return
        val layout = layout()
        val folder = Files.createTempDirectory("bundled-player")
        val files = listOf(clip(layout, folder, "a.mp4", 2), clip(layout, folder, "b.mp4", 2))
        val timeline = Timeline(files.mapIndexed { i, f -> TimelineVod("v$i", f, durationMillis(layout, f), FrameRate(30, 1)) })
        val boundary = timeline.boundaries.single()
        val session = EditorSession(timeline, { it }, player(layout))
        fun position() = session.state.value.positionMillis
        try {
            waitFor("the first picture") { session.frames.value != null }

            // Plays from shortly before the end of VOD 1 on into VOD 2.
            session.seekTo(boundary - 500)
            waitFor("the seek before the boundary") { position() == boundary - 500 }
            session.togglePlay()
            waitFor("playback to pass into VOD 2") { position() > boundary + 500 }
            assertEquals(1, timeline.pointAt(position()).vodIndex)
            assertTrue(session.state.value.playing)

            // A frame step pauses, then lands on frame starts.
            session.nextFrame()
            waitFor("the frame step to pause") { !session.state.value.playing }
            val paused = position()
            val (vod, offset) = timeline.pointAt(paused)
            val rate = timeline.vods[vod].frameRate
            assertEquals(rate.frameStart(rate.frameAt(offset)), offset, "a frame step stopped between frames")

            // One frame back from VOD 2's first frame is VOD 1's last frame, shown by the engine.
            session.seekTo(boundary)
            waitFor("the seek to the boundary") { position() == boundary }
            val firstOfSecond = picture(session)
            session.previousFrame()
            val lastOfFirst = timeline.previousFrame(boundary)
            waitFor("the step back into VOD 1") { position() == lastOfFirst }
            assertTrue(lastOfFirst in boundary - 34 until boundary, "last frame of VOD 1 at $lastOfFirst")
            awaitPicture(session.frames, "the step back across the boundary to show another picture") { it != firstOfSecond }

            // Jumps clamp at both ends; the very end pauses.
            session.jump(-30_000)
            waitFor("the jump back to 0") { position() == 0L }
            session.jump(30_000)
            waitFor("the jump to the end") { position() == timeline.totalMillis }
            assertTrue(!session.state.value.playing)
        } finally {
            session.close()
        }
    }

    @Test
    fun `pausing shows the frame at the paused time`() {
        if (dir == null) return
        val layout = layout()
        val folder = Files.createTempDirectory("bundled-player")
        val file = clip(layout, folder, "a.mp4", 4)
        val timeline = Timeline(listOf(TimelineVod("v0", file, durationMillis(layout, file), FrameRate(30, 1))))
        val session = EditorSession(timeline, { it }, player(layout))
        fun position() = session.state.value.positionMillis
        try {
            waitFor("the first picture") { session.frames.value != null }
            repeat(3) { round ->
                session.togglePlay()
                waitFor("playback to move") { position() > 300 + round * 900L }
                Thread.sleep(300)
                session.togglePlay()
                // The engine shows the paused picture again and again; pausing must not wait for that to stop.
                waitFor("the pause", timeoutMillis = 2_000) { !session.state.value.playing }
                val paused = position()
                val shown = picture(session)

                // The same time, reached by a paused jump from elsewhere, shows the same picture.
                session.seekTo(paused + 1_000)
                waitFor("the jump away") { position() == paused + 1_000 }
                awaitPicture(session.frames, "the jump away to show another picture") { it != shown }
                session.seekTo(paused)
                waitFor("the jump back") { position() == paused }
                awaitPicture(session.frames, "a jump back to $paused ms to show the picture paused there") { it == shown }
            }
        } finally {
            session.close()
        }
    }

    private companion object {
        const val SETTLED_MILLIS = 400L
    }
}
