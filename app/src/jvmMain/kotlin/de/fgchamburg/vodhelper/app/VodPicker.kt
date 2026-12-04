package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.twitch.ChannelVideos
import de.fgchamburg.vodhelper.core.twitch.VideoListResult
import de.fgchamburg.vodhelper.core.vods.VodMarks
import de.fgchamburg.vodhelper.core.vods.VodMessages
import de.fgchamburg.vodhelper.core.vods.VodRow
import de.fgchamburg.vodhelper.core.vods.VodSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads the channel's past broadcasts and lets the user tick the event's VODs, starting from what
 * [project] already has. [onSave] gets the ticked VODs once any removal of marked VODs is confirmed.
 */
@Composable
fun VodPicker(
    project: Project,
    channel: ChannelVideos?,
    rowOf: (vod: Vod, onTwitch: Boolean) -> VodRow,
    thumbnails: ThumbnailLoader,
    onSave: (List<Vod>) -> Unit,
    onCancel: () -> Unit,
) {
    var attempt by remember { mutableStateOf(0) }
    var content by remember { mutableStateOf<VodPickerContent>(VodPickerContent.Loading) }
    var available by remember { mutableStateOf(emptyList<Vod>()) }
    var picked by remember { mutableStateOf(project.vods.map { it.id }.toSet()) }
    var removals by remember { mutableStateOf<List<VodMarks>?>(null) }

    LaunchedEffect(attempt) {
        content = VodPickerContent.Loading
        val result = channel?.let { withContext(Dispatchers.IO) { it.pastBroadcasts() } }
        content = when (result) {
            null -> VodPickerContent.Failed(VodMessages.NOT_CONFIGURED)
            VideoListResult.NotConnected -> VodPickerContent.Failed(VodMessages.NOT_CONNECTED)
            VideoListResult.AccessLost -> VodPickerContent.Failed(VodMessages.ACCESS_LOST)
            VideoListResult.Offline -> VodPickerContent.Failed(VodMessages.OFFLINE)
            is VideoListResult.Failed -> VodPickerContent.Failed(VodMessages.failed(result.reason))
            is VideoListResult.Listed -> {
                // Picked VODs Twitch no longer lists stay, so they can be unticked.
                val listedIds = result.vods.map { it.id }.toSet()
                val gone = project.vods.filter { it.id !in listedIds }
                available = VodSelection.ordered(result.vods + gone).reversed()
                VodPickerContent.Ready(available.map { rowOf(it, it.id in listedIds) })
            }
        }
    }

    VodPickerScreen(
        content = content,
        picked = picked,
        thumbnails = thumbnails,
        onToggle = { id -> picked = if (id in picked) picked - id else picked + id },
        onSave = {
            val chosen = available.filter { it.id in picked }
            val marked = VodSelection.removalsWithMarks(project, chosen.map { it.id }.toSet())
            if (marked.isEmpty()) onSave(chosen) else removals = marked
        },
        onCancel = onCancel,
        onRetry = { attempt++ },
        removals = removals,
        onConfirmRemoval = {
            removals = null
            onSave(available.filter { it.id in picked })
        },
        onKeep = { removals = null },
    )
}
