package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.download.DownloadAction.CANCEL
import de.fgchamburg.vodhelper.core.download.DownloadAction.DOWNLOAD
import de.fgchamburg.vodhelper.core.download.DownloadAction.PAUSE
import de.fgchamburg.vodhelper.core.download.DownloadAction.RESUME
import de.fgchamburg.vodhelper.core.download.DownloadAction.TRY_AGAIN
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.Vod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadStatusTest {
    private fun vod(state: DownloadState, media: MediaInfo? = null) =
        Vod("1", "Weekly", "2026-11-14T13:00:05Z", 60_000, download = state, media = media)

    private fun status(state: DownloadState, live: LiveDownload? = null, media: MediaInfo? = null) =
        DownloadStatus.of(vod(state, media), live)

    private fun assertNaN(progress: Float?) = assertTrue(progress != null && progress.isNaN(), "expected NaN, was $progress")

    @Test
    fun `not started`() {
        assertEquals(DownloadStatusView(DownloadMessages.NOT_DOWNLOADED, false, null, listOf(DOWNLOAD)), status(DownloadState.NOT_STARTED))
    }

    @Test
    fun `waiting its turn`() {
        val waiting = DownloadStatusView(DownloadMessages.WAITING, false, null, listOf(PAUSE, CANCEL))
        assertEquals(waiting, status(DownloadState.DOWNLOADING))
        assertEquals(waiting, status(DownloadState.DOWNLOADING, LiveDownload.Waiting))
    }

    @Test
    fun `starting shows a bar without a known amount`() {
        val view = status(DownloadState.DOWNLOADING, LiveDownload.Starting)
        assertEquals(DownloadMessages.STARTING, view.text)
        assertFalse(view.problem)
        assertNaN(view.progress)
        assertEquals(listOf(PAUSE, CANCEL), view.actions)
    }

    @Test
    fun `running shows its progress`() {
        val progress = DownloadProgress(50, 100, 10, 5)
        assertEquals(
            DownloadStatusView(DownloadMessages.progress(progress), false, 0.5f, listOf(PAUSE, CANCEL)),
            status(DownloadState.DOWNLOADING, LiveDownload.Running(progress)),
        )
        val unknown = status(DownloadState.DOWNLOADING, LiveDownload.Running(DownloadProgress(50, null, null, null)))
        assertEquals("0.0 MB", unknown.text)
        assertNaN(unknown.progress)
        assertEquals(listOf(PAUSE, CANCEL), unknown.actions)
    }

    @Test
    fun `checking can't be stopped`() {
        val view = status(DownloadState.DOWNLOADING, LiveDownload.Checking)
        assertEquals(DownloadMessages.CHECKING, view.text)
        assertFalse(view.problem)
        assertNaN(view.progress)
        assertEquals(emptyList(), view.actions)
    }

    @Test
    fun `retrying is a problem`() {
        assertEquals(
            DownloadStatusView(DownloadMessages.RETRYING, true, null, listOf(PAUSE, CANCEL)),
            status(DownloadState.DOWNLOADING, LiveDownload.Retrying),
        )
    }

    @Test
    fun paused() {
        assertEquals(DownloadStatusView(DownloadMessages.PAUSED, false, null, listOf(RESUME, CANCEL)), status(DownloadState.PAUSED))
    }

    @Test
    fun `failed shows its problem, or that it was interrupted`() {
        assertEquals(
            DownloadStatusView(DownloadMessages.SUBSCRIBERS_ONLY, true, null, listOf(TRY_AGAIN, CANCEL)),
            status(DownloadState.FAILED, LiveDownload.Problem(DownloadMessages.SUBSCRIBERS_ONLY)),
        )
        assertEquals(
            DownloadStatusView(DownloadMessages.INTERRUPTED, true, null, listOf(TRY_AGAIN, CANCEL)),
            status(DownloadState.FAILED),
        )
        assertEquals(
            DownloadStatusView(DownloadMessages.INTERRUPTED, true, null, listOf(TRY_AGAIN, CANCEL)),
            status(DownloadState.FAILED, LiveDownload.Waiting),
        )
    }

    @Test
    fun `done shows the file's length`() {
        val media = MediaInfo(9_131_000)
        assertEquals(
            DownloadStatusView(DownloadMessages.downloaded(media), false, null, emptyList()),
            status(DownloadState.DONE, media = media),
        )
    }

    @Test
    fun `expired can be tried again`() {
        assertEquals(DownloadStatusView(DownloadMessages.EXPIRED, true, null, listOf(TRY_AGAIN)), status(DownloadState.EXPIRED))
    }

    @Test
    fun `download all starts not started, paused and failed vods`() {
        val startable = DownloadState.entries.filter { DownloadStatus.startable(vod(it)) }
        assertEquals(listOf(DownloadState.NOT_STARTED, DownloadState.PAUSED, DownloadState.FAILED), startable)
    }
}
