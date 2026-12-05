package de.fgchamburg.vodhelper.core.player

/** Records calls as text, e.g. "open vods/b.mp4 0 play", "seek 1500". Tests set [timeMillis] and [ended]. */
class FakeVodPlayer : VodPlayer {
    val calls = mutableListOf<String>()
    override var timeMillis: Long? = null
    override var ended = false

    override fun open(file: String, offsetMillis: Long, play: Boolean) {
        calls += "open $file $offsetMillis " + if (play) "play" else "paused"
        ended = false
    }

    override fun play() {
        calls += "play"
    }

    override fun pause() {
        calls += "pause"
    }

    override fun seek(offsetMillis: Long) {
        calls += "seek $offsetMillis"
    }

    override fun release() {
        calls += "release"
    }
}
