package de.fgchamburg.vodhelper.core.player

/**
 * One media player showing one file at a time: libVLC in the app, a fake in tests.
 * Calls come from one thread at a time.
 */
interface VodPlayer {
    /** Opens [file] (an absolute path) at [offsetMillis]; plays if [play], else shows that frame paused. */
    fun open(file: String, offsetMillis: Long, play: Boolean)

    fun play()

    fun pause()

    /** Jumps within the open file. */
    fun seek(offsetMillis: Long)

    /** Time in the open file; null while it isn't known yet (e.g. still opening). */
    val timeMillis: Long?

    /** True once the open file has played to its end. */
    val ended: Boolean

    fun release()
}
