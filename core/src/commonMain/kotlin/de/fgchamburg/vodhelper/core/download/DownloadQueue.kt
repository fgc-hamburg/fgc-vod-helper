package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.Vod
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

sealed interface FetchResult {
    data class Done(val localFile: String, val media: MediaInfo) : FetchResult

    data object Unavailable : FetchResult

    data object SubscribersOnly : FetchResult

    data object ConnectionLost : FetchResult

    data class Failed(val message: String) : FetchResult
}

/** Downloads one VOD into a project folder. Tests use a fake. */
interface VodFetcher {
    /** Runs until done or failed. Cancelling the coroutine stops it and keeps the partial download. */
    suspend fun fetch(folder: String, vod: Vod, onProgress: (DownloadProgress) -> Unit, onChecking: () -> Unit): FetchResult

    /** Deletes the VOD's finished or partial download and its keyframe cache. Blocking file work. */
    fun discard(folder: String, vodId: String)

    /** Bytes already downloaded for [vodId] (its partial file), 0 if none. */
    fun partialBytes(folder: String, vodId: String): Long
}

/**
 * Downloads an open project's VODs one at a time, in project order. Call every method from the UI thread
 * ([scope] runs there); [project] reads the current project and [change] applies and saves a change to it.
 * [ioDispatcher] runs [VodFetcher.discard]. Downloads start only once [after] has ended: the [stop] of the queue
 * this one replaces, so two yt-dlp never write the same file.
 */
class DownloadQueue(
    private val scope: CoroutineScope,
    val folder: String,
    private val fetcher: VodFetcher,
    private val project: () -> Project,
    private val change: ((Project) -> Project) -> Unit,
    private val retryDelay: Duration = 30.seconds,
    private val autoRetries: Int = 3,
    private val after: Job? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val liveState = MutableStateFlow<Map<String, LiveDownload>>(emptyMap())
    val live: StateFlow<Map<String, LiveDownload>> = liveState.asStateFlow()

    private var worker: Job? = null

    /** The VOD being downloaded and its job, a child of [worker]. */
    private var current: Pair<String, Job>? = null

    /** Deletions started by [cancel] that haven't finished, by VOD id. A new download of that VOD waits for its deletion. */
    private val discards = mutableMapOf<String, Job>()

    /** True while a download is running or waiting. */
    val busy: Boolean get() = worker?.isActive == true

    /** Puts startable VODs (not started, paused, failed or expired) in line and starts downloading. */
    fun download(ids: Collection<String>) {
        val startable = project().vods.filter { it.id in ids && it.download in RESTARTABLE }.map { it.id }.toSet()
        if (startable.isEmpty()) return
        setState(startable, DownloadState.DOWNLOADING)
        liveState.update { it + startable.associateWith { LiveDownload.Waiting } }
        startWorker()
    }

    /** Stops a downloading VOD and keeps its partial download; the next one starts. */
    fun pause(id: String) {
        if (vod(id)?.download != DownloadState.DOWNLOADING) return
        setState(setOf(id), DownloadState.PAUSED)
        liveState.update { it - id }
        stopIfRunning(id)
    }

    /** Stops the VOD's download if it runs and deletes its files once it has stopped; the VOD becomes "not downloaded". */
    fun cancel(id: String) {
        if (vod(id)?.download !in CANCELLABLE) return
        change { p ->
            p.copy(
                vods = p.vods.map {
                    if (it.id == id) it.copy(download = DownloadState.NOT_STARTED, localFile = null, media = null) else it
                },
            )
        }
        liveState.update { it - id }
        val running = stopIfRunning(id)
        val discard = scope.launch {
            running?.join()
            // Files left behind are harmless; the VOD is "not downloaded" either way.
            withContext(ioDispatcher) { runCatching { fetcher.discard(folder, id) } }
        }
        discards[id] = discard
        discard.invokeOnCompletion { if (discards[id] === discard) discards.remove(id) }
    }

    /** Starts downloading the VODs already marked downloading, e.g. after the project was opened. */
    fun resumePending() {
        val pending = project().vods.filter { it.download == DownloadState.DOWNLOADING }.map { it.id }
        if (pending.isEmpty()) return
        val running = current?.first
        liveState.update { live -> live + pending.filter { it != running }.associateWith { LiveDownload.Waiting } }
        startWorker()
    }

    /** After the VOD list changed: stops the running download if its VOD is gone or no longer downloading. */
    fun sync() {
        val ids = project().vods.map { it.id }.toSet()
        liveState.update { live -> live.filterKeys { it in ids } }
        val (id, job) = current ?: return
        if (vod(id)?.download != DownloadState.DOWNLOADING) job.cancel()
    }

    /**
     * The project is closing: stops the running download and keeps every VOD's state, so it continues next time.
     * Returns a job that ends once the download and pending deletions have really stopped (and [after] has ended),
     * for the next queue's `after`.
     */
    fun stop(): Job {
        val stopping = listOfNotNull(after, worker) + discards.values
        worker?.cancel()
        worker = null
        current = null
        liveState.value = emptyMap()
        return scope.launch { stopping.joinAll() }
    }

    private fun startWorker() {
        if (busy) return
        worker = scope.launch {
            after?.join()
            while (true) {
                val next = project().vods.firstOrNull { it.download == DownloadState.DOWNLOADING } ?: break
                val job = launch { downloadWithRetries(next.id) }
                current = next.id to job
                job.join()
                current = null
            }
        }
    }

    private suspend fun downloadWithRetries(id: String) {
        // Cancelled a moment ago: its old files go first, so the deletion can't hit the new download.
        discards[id]?.join()
        var retries = 0
        while (true) {
            val vod = vod(id) ?: return
            setLive(id, LiveDownload.Starting)
            val result = try {
                fetcher.fetch(
                    folder,
                    vod,
                    onProgress = { setLive(id, LiveDownload.Running(it)) },
                    onChecking = { setLive(id, LiveDownload.Checking) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FetchResult.Failed(DownloadMessages.failed(e.message ?: e::class.simpleName ?: "unknown error"))
            }
            currentCoroutineContext().ensureActive()
            // Paused, cancelled or removed meanwhile: the result no longer counts.
            if (vod(id)?.download != DownloadState.DOWNLOADING) return
            when (result) {
                is FetchResult.Done -> finish(id, null) {
                    it.copy(download = DownloadState.DONE, localFile = result.localFile, media = result.media, lengthMillis = result.media.durationMillis)
                }
                FetchResult.Unavailable -> finish(id, null) { it.copy(download = DownloadState.EXPIRED) }
                FetchResult.SubscribersOnly -> fail(id, DownloadMessages.SUBSCRIBERS_ONLY)
                is FetchResult.Failed -> fail(id, result.message)
                FetchResult.ConnectionLost -> {
                    // Data arrived during this attempt: the connection worked for a while, so the count starts again.
                    if (liveState.value[id] is LiveDownload.Running) retries = 0
                    if (retries < autoRetries) {
                        setLive(id, LiveDownload.Retrying)
                        delay(retryDelay)
                        retries++
                        continue
                    }
                    fail(id, DownloadMessages.CONNECTION_LOST)
                }
            }
            return
        }
    }

    private fun fail(id: String, message: String) =
        finish(id, LiveDownload.Problem(message)) { it.copy(download = DownloadState.FAILED) }

    /** Records [id]'s outcome, if it is still downloading. [live] null removes it from [live]. */
    private fun finish(id: String, live: LiveDownload?, update: (Vod) -> Vod) {
        change { p -> p.copy(vods = p.vods.map { if (it.id == id && it.download == DownloadState.DOWNLOADING) update(it) else it }) }
        liveState.update { if (live == null) it - id else it + (id to live) }
    }

    /** Cancels [id]'s download if it is the one running and returns its job. */
    private fun stopIfRunning(id: String): Job? {
        val (runningId, job) = current ?: return null
        if (runningId != id) return null
        job.cancel()
        return job
    }

    private fun setState(ids: Set<String>, state: DownloadState) {
        change { p -> p.copy(vods = p.vods.map { if (it.id in ids) it.copy(download = state) else it }) }
    }

    /** May be called from any thread. */
    private fun setLive(id: String, live: LiveDownload) = liveState.update { it + (id to live) }

    private fun vod(id: String) = project().vods.firstOrNull { it.id == id }

    private companion object {
        val RESTARTABLE = setOf(DownloadState.NOT_STARTED, DownloadState.PAUSED, DownloadState.FAILED, DownloadState.EXPIRED)
        val CANCELLABLE = setOf(DownloadState.DOWNLOADING, DownloadState.PAUSED, DownloadState.FAILED)
    }
}
