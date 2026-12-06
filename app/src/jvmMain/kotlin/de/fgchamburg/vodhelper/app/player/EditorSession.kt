package de.fgchamburg.vodhelper.app.player

import androidx.compose.ui.graphics.ImageBitmap
import de.fgchamburg.vodhelper.core.player.ContinuousPlayback
import de.fgchamburg.vodhelper.core.player.PlaybackState
import de.fgchamburg.vodhelper.core.player.Timeline
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Runs one editor's playback on its own thread: every [ContinuousPlayback] call (and so every engine call) happens
 * there, one after another, so the UI thread never waits on the engine. Publishes the position about 30 times a second.
 */
class EditorSession(val timeline: Timeline, resolve: (String) -> String, private val player: VideoPlayer) {
    private val thread = Executors.newSingleThreadScheduledExecutor { Thread(it, "editor-playback").apply { isDaemon = true } }
    private val playback = ContinuousPlayback(timeline, resolve, player)
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state
    val frames: StateFlow<ImageBitmap?> get() = player.frames

    /** Only the newest seek still waiting runs, so dragging along the time bar doesn't queue up old positions. */
    private val pendingSeek = AtomicReference<Long?>(null)

    init {
        run { start() }
        thread.scheduleAtFixedRate({ run { tick() } }, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS)
    }

    fun togglePlay() = run { togglePlay() }

    fun seekTo(globalMillis: Long) {
        if (pendingSeek.getAndSet(globalMillis) == null) {
            run { pendingSeek.getAndSet(null)?.let { seekTo(it) } }
        }
    }

    fun jump(deltaMillis: Long) = run { jump(deltaMillis) }
    fun nextFrame() = run { nextFrame() }
    fun previousFrame() = run { previousFrame() }

    /** Stops playback and frees the engine. The session can't be used afterwards. */
    fun close() {
        if (thread.isShutdown) return
        thread.execute { player.release() }
        thread.shutdown()
    }

    private fun run(action: ContinuousPlayback.() -> Unit) {
        if (thread.isShutdown) return
        thread.execute {
            // A failing engine call must not stop the ticks; the position simply stays where it was.
            runCatching { playback.action() }
            _state.value = playback.state
        }
    }

    private companion object {
        const val TICK_MILLIS = 33L
    }
}
