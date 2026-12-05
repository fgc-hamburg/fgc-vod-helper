package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.DownloadState.DONE
import de.fgchamburg.vodhelper.core.project.DownloadState.DOWNLOADING
import de.fgchamburg.vodhelper.core.project.DownloadState.EXPIRED
import de.fgchamburg.vodhelper.core.project.DownloadState.FAILED
import de.fgchamburg.vodhelper.core.project.DownloadState.NOT_STARTED
import de.fgchamburg.vodhelper.core.project.DownloadState.PAUSED
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.project.Vod
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class DownloadQueueTest {
    private val media = MediaInfo(5_000, VideoSettings("h264", 1920, 1080, "60/1", "yuv420p"), AudioSettings("aac", 48_000, 2))
    private val progress = DownloadProgress(50, 100, 10, 5)

    /** Gives a stopped fetch time to end (see [FakeFetcher.fetch]). advanceUntilIdle skips backgroundScope, where the queue runs. */
    private fun TestScope.letStop() {
        advanceTimeBy(2.seconds)
        runCurrent()
    }

    private fun vod(id: String, state: DownloadState = NOT_STARTED) =
        Vod(id, "Weekly $id", "2026-11-14T13:00:05Z", 1_000, download = state)

    /** One fetch the queue started; the test finishes it by completing [result]. */
    private class Fetch(val vod: Vod, val onProgress: (DownloadProgress) -> Unit, val onChecking: () -> Unit) {
        val result = CompletableDeferred<FetchResult>()
    }

    private class FakeFetcher : VodFetcher {
        val fetches = mutableListOf<Fetch>()

        /** What happened, in order: "fetch a", "end a" (the fetch coroutine finished, also when cancelled), "discard a". */
        val events = mutableListOf<String>()
        var cancelled = 0

        override suspend fun fetch(
            folder: String,
            vod: Vod,
            onProgress: (DownloadProgress) -> Unit,
            onChecking: () -> Unit,
        ): FetchResult {
            val fetch = Fetch(vod, onProgress, onChecking)
            fetches += fetch
            events += "fetch ${vod.id}"
            try {
                return fetch.result.await()
            } catch (e: CancellationException) {
                cancelled++
                // Like yt-dlp, it takes a moment to stop.
                withContext(NonCancellable) { delay(1.seconds) }
                throw e
            } finally {
                events += "end ${vod.id}"
            }
        }

        /** Thrown by [discard] after recording it, like a file that is still in use on Windows. */
        var discardError: Exception? = null

        override fun discard(folder: String, vodId: String) {
            events += "discard $vodId"
            discardError?.let { throw it }
        }

        override fun partialBytes(folder: String, vodId: String) = 0L

        fun last() = fetches.last()

        fun ids() = fetches.map { it.vod.id }
    }

    private class Harness(test: TestScope, vararg vods: Vod) {
        var project = Project(name = "Weekly", vods = vods.toList())
        val fetcher = FakeFetcher()
        val queue = DownloadQueue(
            scope = test.backgroundScope,
            folder = "/projects/Weekly",
            fetcher = fetcher,
            project = { project },
            change = { f -> project = f(project) },
            ioDispatcher = StandardTestDispatcher(test.testScheduler),
        )

        fun vod(id: String) = project.vods.first { it.id == id }

        fun state(id: String) = vod(id).download

        fun live(id: String) = queue.live.value[id]
    }

    @Test
    fun `downloads one vod at a time in project order and records the result`() = runTest {
        val h = Harness(this, vod("a"), vod("b"))
        h.queue.download(listOf("b", "a"))
        runCurrent()
        assertEquals(listOf("a"), h.fetcher.ids())
        assertTrue(h.queue.busy)
        assertEquals(DOWNLOADING, h.state("b"))
        assertEquals(LiveDownload.Waiting, h.live("b"))

        h.fetcher.last().result.complete(FetchResult.Done("vods/a.mp4", media))
        runCurrent()
        assertEquals(listOf("a", "b"), h.fetcher.ids())
        h.fetcher.last().result.complete(FetchResult.Done("vods/b.mp4", media))
        runCurrent()

        val a = h.vod("a")
        assertEquals(DONE, a.download)
        assertEquals("vods/a.mp4", a.localFile)
        assertEquals(media, a.media)
        assertEquals(5_000, a.lengthMillis)
        assertEquals(DONE, h.state("b"))
        assertEquals(emptyMap(), h.queue.live.value)
        assertFalse(h.queue.busy)
    }

    @Test
    fun `progress shows while running`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        assertEquals(LiveDownload.Starting, h.live("a"))
        h.fetcher.last().onProgress(progress)
        assertEquals(LiveDownload.Running(progress), h.live("a"))
        h.fetcher.last().onChecking()
        assertEquals(LiveDownload.Checking, h.live("a"))
    }

    @Test
    fun `pause stops the running download and starts the next`() = runTest {
        val h = Harness(this, vod("a"), vod("b"))
        h.queue.download(listOf("a", "b"))
        runCurrent()
        h.queue.pause("a")
        letStop()
        assertEquals(PAUSED, h.state("a"))
        assertNull(h.live("a"))
        assertEquals(1, h.fetcher.cancelled)
        assertEquals(listOf("fetch a", "end a", "fetch b"), h.fetcher.events)
    }

    @Test
    fun `a result arriving after pause is ignored`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.fetcher.last().result.complete(FetchResult.Done("vods/a.mp4", media))
        h.queue.pause("a")
        letStop()
        assertEquals(PAUSED, h.state("a"))
        assertNull(h.vod("a").media)
    }

    @Test
    fun `resume puts a paused vod back in line`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.queue.pause("a")
        letStop()
        assertFalse(h.queue.busy)

        h.queue.download(listOf("a"))
        runCurrent()
        assertEquals(DOWNLOADING, h.state("a"))
        assertEquals(listOf("a", "a"), h.fetcher.ids())
        h.fetcher.last().result.complete(FetchResult.Done("vods/a.mp4", media))
        runCurrent()
        assertEquals(DONE, h.state("a"))
    }

    @Test
    fun `cancel stops the download and deletes its files`() = runTest {
        val h = Harness(this, vod("a"), vod("b"))
        h.queue.download(listOf("a", "b"))
        runCurrent()
        h.queue.cancel("a")
        assertEquals(NOT_STARTED, h.state("a"))
        assertNull(h.live("a"))
        assertFalse("discard a" in h.fetcher.events, "discards only once the download stopped")
        letStop()
        assertEquals(1, h.fetcher.events.count { it == "discard a" })
        assertTrue(h.fetcher.events.indexOf("end a") < h.fetcher.events.indexOf("discard a"))
        assertEquals("b", h.fetcher.last().vod.id)
    }

    @Test
    fun `cancel clears a failed or paused download and its files`() = runTest {
        val done = vod("a", PAUSED).copy(localFile = "vods/a.mp4", media = media)
        val h = Harness(this, done, vod("b", FAILED))
        h.queue.cancel("a")
        h.queue.cancel("b")
        runCurrent()
        assertEquals(NOT_STARTED, h.state("a"))
        assertNull(h.vod("a").localFile)
        assertNull(h.vod("a").media)
        assertEquals(NOT_STARTED, h.state("b"))
        assertEquals(listOf("discard a", "discard b"), h.fetcher.events)
    }

    @Test
    fun `downloading again right after cancel waits until the old files are deleted`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.queue.cancel("a")
        h.queue.download(listOf("a"))
        letStop()
        assertEquals(listOf("fetch a", "end a", "discard a", "fetch a"), h.fetcher.events)
        assertEquals(DOWNLOADING, h.state("a"))
    }

    @Test
    fun `cancel still clears the vod when its files can't be deleted`() = runTest {
        val h = Harness(this, vod("a", PAUSED))
        h.fetcher.discardError = IllegalStateException("file in use")
        h.queue.cancel("a")
        runCurrent()
        assertEquals(listOf("discard a"), h.fetcher.events)
        assertEquals(NOT_STARTED, h.state("a"))
    }

    @Test
    fun `an expired vod is marked expired`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.fetcher.last().result.complete(FetchResult.Unavailable)
        runCurrent()
        assertEquals(EXPIRED, h.state("a"))
        assertNull(h.live("a"))
    }

    @Test
    fun `try again on an expired vod downloads it again`() = runTest {
        val h = Harness(this, vod("a", EXPIRED))
        h.queue.download(listOf("a"))
        runCurrent()
        assertEquals(DOWNLOADING, h.state("a"))
        assertEquals(listOf("a"), h.fetcher.ids())
    }

    @Test
    fun `a subscriber-only vod fails with its message`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.fetcher.last().result.complete(FetchResult.SubscribersOnly)
        runCurrent()
        assertEquals(FAILED, h.state("a"))
        assertEquals(LiveDownload.Problem(DownloadMessages.SUBSCRIBERS_ONLY), h.live("a"))
    }

    @Test
    fun `a yt-dlp failure shows its message`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.fetcher.last().result.complete(FetchResult.Failed("yt-dlp broke"))
        runCurrent()
        assertEquals(FAILED, h.state("a"))
        assertEquals(LiveDownload.Problem("yt-dlp broke"), h.live("a"))
    }

    @Test
    fun `an unexpected error fails the vod and the next one starts`() = runTest {
        val h = Harness(this, vod("a"), vod("b"))
        h.queue.download(listOf("a", "b"))
        runCurrent()
        h.fetcher.last().result.completeExceptionally(IllegalStateException("disk gone"))
        runCurrent()
        assertEquals(FAILED, h.state("a"))
        assertEquals(LiveDownload.Problem(DownloadMessages.failed("disk gone")), h.live("a"))
        assertEquals(listOf("a", "b"), h.fetcher.ids())
    }

    @Test
    fun `try again clears the problem`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.fetcher.last().result.complete(FetchResult.Failed("yt-dlp broke"))
        runCurrent()
        h.queue.download(listOf("a"))
        assertEquals(LiveDownload.Waiting, h.live("a"))
        runCurrent()
        assertEquals(LiveDownload.Starting, h.live("a"))
    }

    @Test
    fun `a lost connection retries by itself, then waits for the user`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()

        fun loseConnection() {
            h.fetcher.last().result.complete(FetchResult.ConnectionLost)
            runCurrent()
        }

        fun retryAfterDelay() {
            val fetches = h.fetcher.fetches.size
            assertEquals(LiveDownload.Retrying, h.live("a"))
            assertEquals(DOWNLOADING, h.state("a"))
            advanceTimeBy(29.seconds)
            runCurrent()
            assertEquals(fetches, h.fetcher.fetches.size, "waits 30 s before trying again")
            advanceTimeBy(1.seconds)
            runCurrent()
            assertEquals(fetches + 1, h.fetcher.fetches.size)
        }

        loseConnection()
        retryAfterDelay()
        loseConnection()
        retryAfterDelay()
        // Data arrived: the count starts again.
        h.fetcher.last().onProgress(progress)
        loseConnection()
        retryAfterDelay()
        loseConnection()
        retryAfterDelay()
        loseConnection()
        retryAfterDelay()
        loseConnection()

        assertEquals(6, h.fetcher.fetches.size)
        assertEquals(FAILED, h.state("a"))
        assertEquals(LiveDownload.Problem(DownloadMessages.CONNECTION_LOST), h.live("a"))
        assertFalse(h.queue.busy)
    }

    @Test
    fun `pausing while waiting to retry stops the retry`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        h.fetcher.last().result.complete(FetchResult.ConnectionLost)
        runCurrent()
        h.queue.pause("a")
        advanceTimeBy(60.seconds)
        runCurrent()
        assertEquals(1, h.fetcher.fetches.size)
        assertEquals(PAUSED, h.state("a"))
        assertNull(h.live("a"))
    }

    @Test
    fun `stop keeps unfinished downloads for next time`() = runTest {
        val h = Harness(this, vod("a"), vod("b"))
        h.queue.download(listOf("a", "b"))
        runCurrent()
        h.queue.stop()
        letStop()
        assertEquals(1, h.fetcher.cancelled)
        assertEquals(listOf("a"), h.fetcher.ids())
        assertEquals(DOWNLOADING, h.state("a"))
        assertEquals(DOWNLOADING, h.state("b"))
        assertFalse(h.fetcher.events.any { it.startsWith("discard") })
        assertFalse(h.queue.busy)
    }

    @Test
    fun `a queue started after another stopped waits for its download to end`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()
        val stopped = h.queue.stop()
        // The same project opened again right away.
        val reopened = DownloadQueue(
            scope = backgroundScope,
            folder = h.queue.folder,
            fetcher = h.fetcher,
            project = { h.project },
            change = { f -> h.project = f(h.project) },
            after = stopped,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        reopened.resumePending()
        runCurrent()
        assertEquals(listOf("fetch a"), h.fetcher.events)
        letStop()
        assertEquals(listOf("fetch a", "end a", "fetch a"), h.fetcher.events)
    }

    @Test
    fun `a queue stopped while waiting still waits for the one before it`() = runTest {
        val h = Harness(this, vod("a"))
        h.queue.download(listOf("a"))
        runCurrent()

        fun next(after: kotlinx.coroutines.Job) = DownloadQueue(
            scope = backgroundScope,
            folder = h.queue.folder,
            fetcher = h.fetcher,
            project = { h.project },
            change = { f -> h.project = f(h.project) },
            after = after,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        val second = next(h.queue.stop())
        second.resumePending()
        runCurrent()
        val third = next(second.stop())
        third.resumePending()
        runCurrent()
        assertEquals(listOf("fetch a"), h.fetcher.events)
        letStop()
        assertEquals(listOf("fetch a", "end a", "fetch a"), h.fetcher.events)
    }

    @Test
    fun `resume pending restarts unfinished downloads`() = runTest {
        val h = Harness(this, vod("a", DOWNLOADING), vod("b", PAUSED), vod("c", DOWNLOADING))
        h.queue.resumePending()
        runCurrent()
        assertEquals(listOf("a"), h.fetcher.ids())
        assertEquals(LiveDownload.Waiting, h.live("c"))
        assertNull(h.live("b"))
        h.fetcher.last().result.complete(FetchResult.Done("vods/a.mp4", media))
        runCurrent()
        assertEquals(listOf("a", "c"), h.fetcher.ids())
        assertEquals(PAUSED, h.state("b"))
    }

    @Test
    fun `removing a downloading vod stops it`() = runTest {
        val h = Harness(this, vod("a"), vod("b"))
        h.queue.download(listOf("a", "b"))
        runCurrent()
        h.project = h.project.copy(vods = h.project.vods.filter { it.id != "a" })
        h.queue.sync()
        letStop()
        assertEquals(1, h.fetcher.cancelled)
        assertEquals(listOf("a", "b"), h.fetcher.ids())
        assertNull(h.live("a"))
    }
}
