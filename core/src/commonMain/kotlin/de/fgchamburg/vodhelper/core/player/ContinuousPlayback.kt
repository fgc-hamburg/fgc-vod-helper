package de.fgchamburg.vodhelper.core.player

import kotlin.math.abs

/** [positionMillis] is the global time on the [Timeline]. */
data class PlaybackState(val positionMillis: Long = 0, val playing: Boolean = false)

/**
 * Plays a [Timeline]'s VODs as one video on a single [player], opening one file at a time.
 * [resolve] turns a VOD's project-relative file into the absolute path the player opens.
 * Call everything from one thread; call [tick] about every 33 ms.
 */
class ContinuousPlayback(
    private val timeline: Timeline,
    private val resolve: (String) -> String,
    private val player: VodPlayer,
) {
    var state = PlaybackState()
        private set

    /** The VOD open in the player. */
    private var openIndex = 0

    /** Offset in the open VOD just sought to; the player's time is ignored until it gets close, as it may still be the old one. */
    private var target: Long? = null
    private var ticksWaiting = 0

    /** Opens VOD 0 at its start, paused. */
    fun start() {
        state = PlaybackState()
        open(0, 0)
    }

    fun play() {
        if (state.playing) return
        if (state.positionMillis >= timeline.totalMillis) seekTo(0)
        state = state.copy(playing = true)
        if (player.ended) seekTo(state.positionMillis) else player.play()
    }

    /**
     * Pauses on a frame start. The player's time trails the picture it shows while playing, so the paused
     * picture is set again from the time, and the time bar and the picture agree.
     */
    fun pause() {
        if (!state.playing) return
        stop()
        seekTo(timeline.frameStartAt(state.positionMillis))
    }

    /** Pauses where the player is, without moving the picture. */
    private fun stop() {
        followPlayer()
        player.pause()
        state = state.copy(playing = false)
    }

    fun togglePlay() = if (state.playing) pause() else play()

    /** Clamped to the timeline; keeps playing or paused as it was, except that the very end pauses. */
    fun seekTo(globalMillis: Long) {
        val global = timeline.clamp(globalMillis)
        if (global == timeline.totalMillis && state.playing) {
            player.pause()
            state = state.copy(playing = false)
        }
        val point = timeline.pointAt(global)
        if (point.vodIndex == openIndex && !player.ended) {
            player.seek(point.offsetMillis)
            waitFor(point.offsetMillis)
        } else {
            open(point.vodIndex, point.offsetMillis)
        }
        state = state.copy(positionMillis = global)
    }

    fun jump(deltaMillis: Long) = seekTo(state.positionMillis + deltaMillis)

    fun nextFrame() {
        if (state.playing) stop()
        seekTo(timeline.nextFrame(state.positionMillis))
    }

    fun previousFrame() {
        if (state.playing) stop()
        seekTo(timeline.previousFrame(state.positionMillis))
    }

    fun tick() {
        if (!state.playing) return
        if (!player.ended) {
            if (target != null) ticksWaiting++
            followPlayer()
            return
        }
        if (openIndex + 1 < timeline.vods.size) {
            open(openIndex + 1, 0)
            state = state.copy(positionMillis = timeline.starts[openIndex])
        } else {
            state = PlaybackState(timeline.totalMillis, playing = false)
        }
    }

    private fun open(index: Int, offsetMillis: Long) {
        player.open(resolve(timeline.vods[index].localFile), offsetMillis, play = state.playing)
        openIndex = index
        waitFor(offsetMillis)
    }

    private fun waitFor(offsetMillis: Long) {
        target = offsetMillis
        ticksWaiting = 0
    }

    private fun followPlayer() {
        val time = player.timeMillis ?: return
        val waitingFor = target
        if (waitingFor != null) {
            if (abs(time - waitingFor) > MAX_SEEK_DRIFT_MILLIS && ticksWaiting < MAX_WAIT_TICKS) return
            target = null
        }
        val duration = timeline.vods[openIndex].durationMillis
        state = state.copy(positionMillis = timeline.starts[openIndex] + time.coerceIn(0, duration))
    }

    private companion object {
        const val MAX_SEEK_DRIFT_MILLIS = 1_500L
        const val MAX_WAIT_TICKS = 30
    }
}
