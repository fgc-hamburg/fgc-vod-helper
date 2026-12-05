package de.fgchamburg.vodhelper.app.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag

/** The video picture, letterboxed on black. [frame] is null before the first picture arrives. */
@Composable
fun VideoSurface(frame: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier.background(Color.Black).testTag("video"), contentAlignment = Alignment.Center) {
        frame?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}
