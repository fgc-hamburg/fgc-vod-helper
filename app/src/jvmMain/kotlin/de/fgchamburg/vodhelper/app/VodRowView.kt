package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.vods.VodRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One VOD: thumbnail, title, date and length, days left on Twitch. [leading] is e.g. a checkbox. */
@Composable
fun VodRowView(
    row: VodRow,
    thumbnails: ThumbnailLoader,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        VodThumbnail(row, thumbnails)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleSmall)
            Text("${row.date} · ${row.length}", style = MaterialTheme.typography.bodyMedium)
            row.expiry?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.expiresSoon) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            row.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun VodThumbnail(row: VodRow, thumbnails: ThumbnailLoader) {
    val image by produceState<ImageBitmap?>(null, row.thumbnailUrl, thumbnails) {
        value = if (row.thumbnailUrl.isBlank()) null else withContext(Dispatchers.IO) { thumbnails.load(row.thumbnailUrl) }
    }
    Box(Modifier.size(160.dp, 90.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
        image?.let {
            Image(
                it,
                contentDescription = null, // the title next to it says what it is
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().testTag("thumbnail-${row.id}"),
            )
        }
    }
}
