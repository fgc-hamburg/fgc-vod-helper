package de.fgchamburg.vodhelper.app.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Memory
import com.sun.jna.Pointer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * A [VideoPlayer] on the bundled libVLC engine. libVLC decodes each frame into our memory ("RV32", which is
 * BGRA on the little-endian machines we run on), and the frame is published to [frames] for Compose to draw.
 * Nothing native is drawn into the window.
 */
class LibVlcPlayer(private val vlc: LibVlc, extraArgs: List<String> = emptyList()) : VideoPlayer {
    private val instance: Pointer =
        vlc.libvlc_new(ARGS.size + extraArgs.size, (ARGS + extraArgs).toTypedArray())
            ?: throw IllegalStateException(vlc.libvlc_errmsg() ?: "libVLC didn't start")
    private val player: Pointer = vlc.libvlc_media_player_new(instance)
        ?: throw IllegalStateException(vlc.libvlc_errmsg() ?: "libVLC couldn't create a player").also { vlc.libvlc_release(instance) }

    private val _frames = MutableStateFlow<ImageBitmap?>(null)

    /** The newest frame. Frames replaced before they were drawn are freed by the garbage collector. */
    override val frames: StateFlow<ImageBitmap?> = _frames

    /**
     * How many different pictures libVLC has shown. While paused it shows the same picture again several times a
     * second; those repeats aren't counted or published.
     */
    @Volatile var frameCount: Long = 0
        private set

    /** How many times libVLC has shown a picture, repeats included (a still scene shows the same picture again). */
    @Volatile private var shownCount: Long = 0

    // Touched only on libVLC's video thread (setup, lock, display, cleanup run there one after another).
    private var buffer: Memory? = null
    private var width = 0
    private var height = 0
    private var bytes = ByteArray(0)
    private var previous = ByteArray(0)

    // Kept in fields: JNA callbacks must stay reachable as long as libVLC may call them.
    private val setup = LibVlc.FormatCallback { _, chroma, widthPtr, heightPtr, pitches, lines ->
        val (w, h) = fit(widthPtr.getInt(0), heightPtr.getInt(0))
        chroma.write(0, "RV32".toByteArray(Charsets.US_ASCII), 0, 4)
        widthPtr.setInt(0, w)
        heightPtr.setInt(0, h)
        pitches.setInt(0, w * 4)
        lines.setInt(0, h)
        width = w
        height = h
        bytes = ByteArray(w * 4 * h)
        previous = ByteArray(0)
        // 32-byte aligned, as libVLC's video filters expect.
        buffer = Memory(w * 4L * h + 32).align(32) as Memory
        1
    }
    private val cleanup = LibVlc.CleanupCallback { buffer = null }
    private val lock = LibVlc.LockCallback { _, planes ->
        planes.setPointer(0, buffer)
        null
    }
    private val display = LibVlc.DisplayCallback { _, _ ->
        val source = buffer ?: return@DisplayCallback
        source.read(0, bytes, 0, bytes.size)
        shownCount++
        if (bytes.contentEquals(previous)) return@DisplayCallback
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
        // makeRaster copies the pixels, so the two arrays can swap roles.
        _frames.value = Image.makeRaster(info, bytes, width * 4).toComposeImageBitmap()
        val shown = bytes
        bytes = previous.takeIf { it.size == shown.size } ?: ByteArray(shown.size)
        previous = shown
        frameCount++
    }

    init {
        vlc.libvlc_video_set_format_callbacks(player, setup, cleanup)
        vlc.libvlc_video_set_callbacks(player, lock, null, display, null)
    }

    /**
     * libVLC ignores `:start-time` together with `:start-paused`, so the file starts playing and jumps to
     * [offsetMillis] while playing; to open paused, see [showPausedAt].
     */
    override fun open(file: String, offsetMillis: Long, play: Boolean) {
        vlc.libvlc_media_player_stop(player)
        val media = vlc.libvlc_media_new_path(instance, file) ?: throw IllegalStateException("libVLC couldn't open $file")
        try {
            vlc.libvlc_media_player_set_media(player, media)
        } finally {
            vlc.libvlc_media_release(media)
        }
        if (!play) return showPausedAt(offsetMillis)
        vlc.libvlc_media_player_play(player)
        waitForState(STATE_PLAYING)
        if (offsetMillis > 0) vlc.libvlc_media_player_set_time(player, offsetMillis)
    }

    /**
     * Plays muted, jumps to [offsetMillis], waits for a picture from there, pauses, and jumps to [offsetMillis] once
     * more, so the picture of that time is on screen. Jumping only while paused can leave an old picture on screen:
     * right after opening, and now and then later on (libVLC 3 stops drawing paused jumps; playing briefly cures it).
     * That last paused jump can go undrawn too, leaving a later frame from the brief playing on screen, so it is
     * repeated (at most [PAUSED_OPEN_ATTEMPTS] times) until it shows a new picture. Blocks the calling (playback)
     * thread for that; sound stays off until the picture is in place.
     */
    private fun showPausedAt(offsetMillis: Long) {
        vlc.libvlc_audio_set_mute(player, 1)
        for (attempt in 1..PAUSED_OPEN_ATTEMPTS) {
            vlc.libvlc_media_player_play(player)
            waitForState(STATE_PLAYING)
            vlc.libvlc_media_player_set_time(player, offsetMillis)
            val shown = shownCount
            waitUntil { shownCount > shown && (timeMillis ?: 0) >= offsetMillis - 100 }
            pause()
            val paused = frameCount
            vlc.libvlc_media_player_set_time(player, offsetMillis)
            if (waitUntil(PAUSED_PICTURE_NANOS) { frameCount > paused }) break
        }
        vlc.libvlc_audio_set_mute(player, 0)
    }

    /** Waits (at most [OPEN_TIMEOUT_NANOS]) until libVLC is in [state], has ended or failed. */
    private fun waitForState(state: Int) = waitUntil {
        vlc.libvlc_media_player_get_state(player).let { it == state || it == LibVlc.STATE_ENDED || it == LibVlc.STATE_ERROR }
    }

    /** False when [timeoutNanos] passed first. */
    private fun waitUntil(timeoutNanos: Long = OPEN_TIMEOUT_NANOS, done: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + timeoutNanos
        while (!done()) {
            if (System.nanoTime() > deadline) return false
            Thread.sleep(5)
        }
        return true
    }

    override fun play() = vlc.libvlc_media_player_set_pause(player, 0)

    /**
     * Returns once VLC has paused and its last decoded frames are on screen: a jump sent earlier is overtaken
     * by those frames, and the picture ends up later than the time.
     */
    override fun pause() {
        vlc.libvlc_media_player_set_pause(player, 1)
        waitForState(STATE_PAUSED)
        var shown = frameCount
        var since = System.nanoTime()
        waitUntil {
            if (frameCount != shown) {
                shown = frameCount
                since = System.nanoTime()
            }
            System.nanoTime() - since > FRAMES_SETTLED_NANOS
        }
    }

    /**
     * While paused, waits for the jump's picture. When none comes, the picture is set the slow way ([showPausedAt]);
     * that also happens, harmlessly, when the jump lands on the picture already shown.
     */
    override fun seek(offsetMillis: Long) {
        val paused = vlc.libvlc_media_player_get_state(player) == STATE_PAUSED
        val shown = frameCount
        vlc.libvlc_media_player_set_time(player, offsetMillis)
        if (paused && !waitUntil(PAUSED_PICTURE_NANOS) { frameCount > shown }) showPausedAt(offsetMillis)
    }

    override val timeMillis: Long?
        get() = vlc.libvlc_media_player_get_time(player).takeIf { it >= 0 }

    override val ended: Boolean
        get() = vlc.libvlc_media_player_get_state(player).let { it == LibVlc.STATE_ENDED || it == LibVlc.STATE_ERROR }

    override fun release() {
        vlc.libvlc_media_player_stop(player)
        vlc.libvlc_media_player_release(player)
        vlc.libvlc_release(instance)
    }

    companion object {
        private const val STATE_PLAYING = 3
        private const val STATE_PAUSED = 4
        private const val OPEN_TIMEOUT_NANOS = 3_000_000_000L
        private const val FRAMES_SETTLED_NANOS = 150_000_000L
        private const val PAUSED_PICTURE_NANOS = 300_000_000L
        private const val PAUSED_OPEN_ATTEMPTS = 3

        /** Fixed engine settings, so playback is the same on every machine (no user VLC settings). */
        val ARGS = listOf(
            "--ignore-config", "--no-video-title-show", "--no-osd", "--no-snapshot-preview",
            "--no-sub-autodetect-file", "--no-stats", "--quiet",
        )

        /** Frames are drawn at most at 1920×1080, keeping the shape; sizes stay even. */
        fun fit(w: Int, h: Int): Pair<Int, Int> {
            if (w <= 0 || h <= 0) return 1920 to 1080
            val scale = minOf(1.0, 1920.0 / w, 1080.0 / h)
            return ((w * scale).toInt() and 1.inv()).coerceAtLeast(2) to ((h * scale).toInt() and 1.inv()).coerceAtLeast(2)
        }
    }
}
