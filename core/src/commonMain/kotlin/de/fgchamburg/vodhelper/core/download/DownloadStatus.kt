package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Vod

enum class DownloadAction { DOWNLOAD, PAUSE, RESUME, TRY_AGAIN, CANCEL }

/** What a VOD row shows about its download. [progress]: null = no bar; NaN = bar without a known amount. */
data class DownloadStatusView(val text: String, val problem: Boolean, val progress: Float?, val actions: List<DownloadAction>)

object DownloadStatus {
    private val stoppable = listOf(DownloadAction.PAUSE, DownloadAction.CANCEL)
    private val failed = listOf(DownloadAction.TRY_AGAIN, DownloadAction.CANCEL)

    fun of(vod: Vod, live: LiveDownload?): DownloadStatusView = when (vod.download) {
        DownloadState.NOT_STARTED -> DownloadStatusView(DownloadMessages.NOT_DOWNLOADED, false, null, listOf(DownloadAction.DOWNLOAD))
        DownloadState.DOWNLOADING -> downloading(live)
        DownloadState.PAUSED ->
            DownloadStatusView(DownloadMessages.PAUSED, false, null, listOf(DownloadAction.RESUME, DownloadAction.CANCEL))
        DownloadState.FAILED ->
            DownloadStatusView((live as? LiveDownload.Problem)?.message ?: DownloadMessages.INTERRUPTED, true, null, failed)
        DownloadState.DONE -> DownloadStatusView(DownloadMessages.downloaded(vod.media), false, null, emptyList())
        DownloadState.EXPIRED -> DownloadStatusView(DownloadMessages.EXPIRED, true, null, listOf(DownloadAction.TRY_AGAIN))
    }

    private fun downloading(live: LiveDownload?): DownloadStatusView = when (live) {
        LiveDownload.Starting -> DownloadStatusView(DownloadMessages.STARTING, false, Float.NaN, stoppable)
        is LiveDownload.Running ->
            DownloadStatusView(DownloadMessages.progress(live.progress), false, live.progress.fraction?.toFloat() ?: Float.NaN, stoppable)
        LiveDownload.Checking -> DownloadStatusView(DownloadMessages.CHECKING, false, Float.NaN, emptyList())
        LiveDownload.Retrying -> DownloadStatusView(DownloadMessages.RETRYING, true, null, stoppable)
        null, LiveDownload.Waiting, is LiveDownload.Problem -> DownloadStatusView(DownloadMessages.WAITING, false, null, stoppable)
    }

    /** VODs "Download all" starts. */
    fun startable(vod: Vod) = vod.download in setOf(DownloadState.NOT_STARTED, DownloadState.PAUSED, DownloadState.FAILED)
}
