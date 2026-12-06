package de.fgchamburg.vodhelper.app

import androidx.compose.ui.graphics.ImageBitmap
import de.fgchamburg.vodhelper.app.player.VideoPlayer
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow

/** Records every call as text ("open <file> <offset> play|paused", "play", "pause", "seek <ms>", "release"). */
class FakeVideoPlayer : VideoPlayer {
    val calls = CopyOnWriteArrayList<String>()

    @Volatile override var timeMillis: Long? = null

    @Volatile override var ended: Boolean = false

    override val frames = MutableStateFlow<ImageBitmap?>(null)

    override fun open(file: String, offsetMillis: Long, play: Boolean) {
        calls += "open $file $offsetMillis ${if (play) "play" else "paused"}"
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
