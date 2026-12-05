package de.fgchamburg.vodhelper.app.player

import androidx.compose.ui.graphics.ImageBitmap
import de.fgchamburg.vodhelper.core.player.VodPlayer
import kotlinx.coroutines.flow.StateFlow

/** A [VodPlayer] whose pictures the editor draws: [LibVlcPlayer] in the app, a fake in tests. */
interface VideoPlayer : VodPlayer {
    /** The newest picture; null before the first one. */
    val frames: StateFlow<ImageBitmap?>
}
