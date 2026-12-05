# FGC-10: Download picked VODs — Plan

**Ticket:** FGC-10 — Download picked VODs — https://linear.app/xunfosechunfos/issue/FGC-10/download-picked-vods

**Goal:** In an open project, each picked VOD can be downloaded into the project folder at the best quality, with progress, speed and time left, pause / resume / cancel, resume after a closed app or lost connection, a free-space warning before starting, and a clear message when Twitch no longer has the VOD. After a download the app records the video's real length and settings in the project and caches its keyframe list for marking (FGC-13) and export (FGC-16).

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md` — "Main flow" step 3, "Project file", "Determinism", "Parts → Downloader / Timeline", "Constraints" (3 GB/h, 7–60 day retention).

**Carry-overs** (Linear comments on FGC-10):
- FGC-11: updating yt-dlp while a download runs could delete files that download uses → block it. FGC-11's "yt-dlp looks outdated" hint (`ToolMessages.downloadFailed`) is wired into download failures here.
- FGC-8: a VOD picked while still live keeps its length from that moment → after the download, the project takes the file's real length.

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | Picked VODs download into the project folder at the best available quality | `YtDlpCommandTest` (`-f best`, target `vods/<id>.mp4` in the project folder, Twitch URL); `YtDlpVodFetcherTest.a finished download is probed and its keyframes cached`; `DownloadQueueTest.downloads one vod at a time in project order and records the result`; `AppRootTest.download all downloads every vod and saves the result`; manual (Renato, macOS/Windows): download a real VOD |
| 2 | Each VOD shows progress, speed and time left; the user can pause, resume or cancel | `YtDlpProgressTest`; `DownloadMessagesTest.progress text`; `DownloadStatusTest`; `DownloadQueueTest.pause stops the running download and starts the next`, `resume puts a paused vod back in line`, `cancel stops the download and deletes its files`; `ProjectScreenTest.shows each vod's download status and its buttons`; `AppRootTest.pause, resume and cancel a download`; snapshots 50, 51 |
| 3 | A download interrupted by a closed app or lost connection picks up where it stopped | `YtDlpCommandTest` (`--continue`, never `--no-part`); `DownloadQueueTest.a lost connection retries by itself, then waits for the user`, `stop keeps unfinished downloads for next time`, `resume pending restarts unfinished downloads`; `AppRootTest.reopening a project continues its unfinished downloads`; `SystemProcessRunnerTest.stopping a streamed process ends it`; scratch check with the real yt-dlp 2026.10.26 (kill mid-download, rerun, it resumes at the next fragment) — reported in the PR; manual (Renato): quit mid-download and reopen |
| 4 | Before starting, the app warns if there isn't enough free disk space | `DiskEstimateTest`; `AppRootTest.not enough disk space warns before downloading`; snapshot 52 |
| 5 | An expired or unavailable VOD shows a clear message instead of a generic error | `YtDlpErrorsTest` (yt-dlp's real messages); `YtDlpVodFetcherTest.an expired vod / subscriber-only vod / outdated yt-dlp`; `DownloadQueueTest.an expired vod is marked expired`; `DownloadStatusTest`; snapshot 51 |
| — | Agent notes: ffprobe duration + codec settings in the project, keyframe cache | `MediaProbeTest`; `KeyframeCacheTest`; `YtDlpVodFetcherTest.a finished download is probed and its keyframes cached`; `BundledVideoToolsTest.bundled ffprobe reads a generated video` (CI, real tools) |
| — | FGC-11 carry-over: no yt-dlp update during a download | `YtDlpGateTest`; `YtDlpVodFetcherTest.does not start while yt-dlp is being updated` |
| — | FGC-8 carry-over: live-picked VOD length | `DownloadQueueTest.downloads one vod…` (length becomes the file's); `VodSelectionTest.save keeps a downloaded vod's length and media` |

## Approach

### Decisions not written down in the ticket (posted as a Linear comment)

1. **One download at a time**, in the project's VOD order. Others show "Waiting". Better for the disk and for Twitch than parallel downloads, and the first VOD is usable soonest.
2. **Files:** `<project>/vods/<videoId>.mp4`; `Vod.localFile = "vods/<id>.mp4"` once done. yt-dlp's partial files (`<id>.mp4.part`, `.part.ytdl`, `.part-Frag*`, `<id>.temp.mp4`) sit next to it.
3. **yt-dlp flags:** `--ignore-config --no-playlist --newline --progress-template <ours> -f best --continue --abort-on-unavailable-fragments --fragment-retries 10 --retry-sleep fragment:exp=1:20 --ffmpeg-location <bundled ffmpeg folder> -P <project>/vods -o <id>.mp4 https://www.twitch.tv/videos/<id>`.
   - `--abort-on-unavailable-fragments`: yt-dlp's default *skips* fragments it can't fetch, which would leave holes in the video after a lost connection. We fail instead and resume.
   - `--ffmpeg-location`: yt-dlp rewrites Twitch's MPEG-TS stream into a real MP4 with the bundled ffmpeg (its "fixup" step), so the player and export get a normal MP4.
   - `-P` + plain `-o <id>.mp4`: the project folder never goes through yt-dlp's output template, so a `%` in a folder name can't break it.
4. **Pause / cancel / close:** pause stops yt-dlp and keeps the partial files; resume reruns the same command and yt-dlp continues from its `.ytdl` fragment index. Cancel stops it and deletes the VOD's files (and its keyframe cache); the VOD goes back to "not downloaded". **Closing the project or quitting the app stops downloads but keeps them "downloading" in `project.json`; opening the project again continues them automatically.** The VODs section says so while downloads run.
5. **Lost connection:** yt-dlp retries each fragment itself (10 times, waiting up to 20 s). If it still gives up, the app tries again by itself after 30 s, up to 3 times in a row (the count resets whenever data arrives), then shows "connection lost" with **Try again**.
6. **Disk check** before starting (Download, Resume, Try again, Download all; not on the automatic continue at reopen): needed = Σ over every VOD that will be downloading of (estimate − bytes already in its `.part` file, at least 0) + the largest single estimate (yt-dlp's fixup writes a second copy of the file before replacing it). Estimate = length × 3 GB/h (Agent notes). Warn if needed > free space, with **Download anyway** / **Cancel** — it's an estimate, so the user can go ahead.
7. **Messages:** expired / deleted (yt-dlp "Video <id> does not exist", HTTP 404/410) → state **expired** with "Twitch no longer has this VOD…". Subscriber-only (yt-dlp "subscriber-only content") → failed with its own message (fixable on Twitch). Connection lost → its own message. Anything else → FGC-11's `ToolMessages.downloadFailed(reason, output)`, which adds "update yt-dlp in Settings" when the output looks like an outdated yt-dlp. Expired VODs keep a **Try again** button in case Twitch had a hiccup.
8. **After a download:** ffprobe reads duration and video/audio settings into `Vod.media`; `lengthMillis` becomes the file's duration (FGC-8 carry-over), and is kept on later "Change VODs" saves. The keyframe list goes to `<project>/cache/<id>.keyframes.txt`. The days-left-on-Twitch line is hidden once a VOD is downloaded (left over from FGC-8).
9. **yt-dlp update vs downloads (FGC-11):** a shared `YtDlpGate`: "Check for update" is refused with a message while a download runs, and a download doesn't start while an update runs (it fails with "yt-dlp is being updated, try again in a moment"). Today the screens already keep them apart (Settings is only reachable with the project closed, which stops downloads); the gate keeps it safe if that changes.
10. **Live VODs:** a VOD downloaded while its stream is still live only gets what Twitch has so far. Not handled here (Out of scope).

### Project model (schema 2 → 3)

```kotlin
const val PROJECT_SCHEMA_VERSION = 3

data class Vod(
    val id: String, val title: String, val broadcastStart: String, val lengthMillis: Long,
    val thumbnailUrl: String = "",
    val localFile: String? = null,
    val download: DownloadState = DownloadState.NOT_STARTED,
    /** Read from the downloaded file by ffprobe; null until the download is done. Added in schema 3. */
    val media: MediaInfo? = null,
)

enum class DownloadState { NOT_STARTED("not-started"), DOWNLOADING("downloading"), PAUSED("paused") /* new */, DONE, FAILED, EXPIRED }

@Serializable data class MediaInfo(val durationMillis: Long, val video: VideoSettings? = null, val audio: AudioSettings? = null)
/** [frameRate] exactly as ffprobe gives it, e.g. "60/1" or "30000/1001". */
@Serializable data class VideoSettings(val codec: String, val width: Int, val height: Int, val frameRate: String, val pixelFormat: String)
@Serializable data class AudioSettings(val codec: String, val sampleRate: Int, val channels: Int)
```

`DOWNLOADING` means "the user wants it downloaded and it isn't finished": running, waiting its turn, or interrupted by a closed app.

### Keyframe cache format

`<project>/cache/<vodId>.keyframes.txt`: one integer per line, the presentation time of each video keyframe in **microseconds**, exactly as ffprobe's `pts_time` (6 decimals) without floating point, ascending, `\n` after each line. Written atomically (temp file + move). It is a cache: FGC-13 rebuilds it with the same ffprobe call if it is missing.

### ffprobe calls

- Info: `ffprobe -v error -show_entries format=duration:stream=index,codec_type,codec_name,width,height,r_frame_rate,pix_fmt,sample_rate,channels -of json <file>` → first `video` stream, first `audio` stream, `format.duration` ("3.000000" → 3000 ms, rounded down, no floating point). `sample_rate` comes as a string, `channels` as a number.
- Keyframes: `ffprobe -v error -select_streams v:0 -show_entries packet=pts_time,flags -of csv=p=0 <file>` → lines like `1.000000,K__` (keyframe) / `0.133333,___`. Reads packets only (no decoding), so it is fast on a multi-hour file.

Real output for a 3 s `testsrc` 320×180 30 fps + `sine` 48 kHz stereo AAC fixture (`-g 30`), ffprobe 7.1:

```json
{
    "programs": [

    ],
    "stream_groups": [

    ],
    "streams": [
        { "index": 0, "codec_name": "h264", "codec_type": "video", "width": 320, "height": 180, "pix_fmt": "yuv420p", "r_frame_rate": "30/1" },
        { "index": 1, "codec_name": "aac", "codec_type": "audio", "sample_rate": "48000", "channels": 2, "r_frame_rate": "0/0" }
    ],
    "format": { "duration": "3.000000" }
}
```

Keyframe lines: `0.000000,K__`, then `0.133333,___`, `0.066667,___`, … `1.000000,K__`, … `2.000000,K__` → `[0, 1000000, 2000000]`.

### Progress template

`--progress-template "download:fgc-progress %(progress.downloaded_bytes)s %(progress.total_bytes)s %(progress.total_bytes_estimate)s %(progress.speed)s %(progress.eta)s"` with `--newline` → one line per update, e.g. `fgc-progress 52428800 NA 1503238553.6 12582912.5 116`. `NA` = unknown. Numbers may have decimals; read them as whole numbers rounded down, without floating point. Total = `total_bytes`, else `total_bytes_estimate` (HLS only has the estimate).

### Code

core `commonMain`:
- `project/Project.kt` — model above.
- `vods/VodSelection.kt` — `save` keeps `media`, and keeps `lengthMillis` of a `DONE` VOD.
- `tools/YtDlpErrors.kt` — add `subscribersOnly(output)`, `unavailable(output)`, `connectionLost(output)`, `errorReason(output): String?`.
- `tools/ToolMessages.kt` — add `UPDATE_WHILE_DOWNLOADING`.
- `download/YtDlpProgress.kt` — `DownloadProgress`, template, `parse`.
- `download/YtDlpCommand.kt` — `download(...)`.
- `download/MediaProbe.kt` — ffprobe commands and parsers.
- `download/DiskEstimate.kt` — estimate and check.
- `download/DownloadMessages.kt` — all texts and number formatting.
- `download/DownloadStatus.kt` — `DownloadAction`, `DownloadStatusView`, `DownloadStatus.of(vod, live)`.
- `download/DownloadQueue.kt` — `LiveDownload`, `VodFetcher`, `FetchResult`, `DownloadQueue`.
- `download/DiskSpace.kt` — `fun interface DiskSpace { fun freeBytes(folder: String): Long }`.

core `jvmMain`:
- `vods/VodLabels.kt` — no days-left line once `DONE`.
- `tools/ProcessRunner.kt` — `stream(command, onLine): Int` with a default built on `run`.
- `tools/SystemProcessRunner.kt` — real `stream`: lines as they come, stops the process and its children when the thread is interrupted, and on JVM exit.
- `tools/YtDlpGate.kt`.
- `download/KeyframeCache.kt`, `download/FileStoreDiskSpace.kt`, `download/YtDlpVodFetcher.kt` (+ `DownloadTools`).

app: `DownloadStatusRow.kt` (status line, progress bar, buttons; disk-space dialog), `ProjectScreen.kt` (VODs section), `AppRoot.kt` (queue per open project, tool check, disk check, close, picker save, update gate), `Main.kt` (real fetcher, disk space, gate), `UiSnapshots.kt` (50–52).

## Steps

Each task: test-first, `make check` green, commits prefixed `FGC-10:`.

### Task 1 — Model, schema 3, selection and labels

1. `Project.kt`: schema 3, `PAUSED` (`@SerialName("paused")`, between `DOWNLOADING` and `DONE`), `media`, `MediaInfo`, `VideoSettings`, `AudioSettings` exactly as above.
2. `ProjectJsonTest`: update the golden file test to schema 3 with one `DONE` VOD that has `media` (video + audio) and one `paused` VOD; add `a schema 2 file still loads` (no `media`, gets `media = null`, saved back as 3). Keep the existing older-version tests passing (bump literals as needed).
3. `VodSelection.save`: kept VODs also keep `media`; a kept VOD whose old `download == DONE` keeps its old `lengthMillis` (the file's), others take Twitch's. Test `save keeps a downloaded vod's length and media` (DONE: old length 3_000 kept although Twitch says 9_000; NOT_STARTED: Twitch's length taken).
4. `VodLabels.row`: `expiry = null` and `expiresSoon = false` when `vod.download == DONE`. Test in `VodLabelsTest`.

### Task 2 — Streaming processes and the yt-dlp gate

1. `ProcessRunner`: keep `fun interface` with `run`. Add
   ```kotlin
   /**
    * Runs [command] to the end, giving each output line (stdout and stderr merged) to [onLine] as it comes,
    * and returns the exit code. Interrupting the calling thread stops the program and its child processes,
    * then throws InterruptedException. Throws IOException if it can't start.
    */
   fun stream(command: List<String>, onLine: (String) -> Unit): Int {
       val result = run(command, Duration.INFINITE)
       result.output.lineSequence().filter { it.isNotEmpty() }.forEach(onLine)
       return result.exitCode ?: -1
   }
   ```
   (The default lets simple fakes stay one lambda.)
2. `SystemProcessRunner.stream`: start with `redirectErrorStream(true)`; a reader thread reads lines (`bufferedReader().lineSequence()`) and calls `onLine`; the calling thread `waitFor()`s. On `InterruptedException`: destroy the process's descendants then the process (`destroy()`, then `destroyForcibly()` after 5 s), join the reader (2 s), re-throw. After a normal exit join the reader fully before returning (so no line is lost). Keep every running streamed process in a concurrent set; one JVM shutdown hook (registered once, lazily) destroys whatever is in the set (descendants first) so quitting the app never leaves yt-dlp running.
3. `SystemProcessRunnerTest` (works on macOS and Windows; no `sh`): write a tiny Java source file to a temp dir and run it with `java <file>.java` (single-file launch):
   - `streams lines as they come and returns the exit code`: program prints `one`, `two` (flushed) and exits 3 → `onLine` got `["one","two"]`, returns 3.
   - `stopping a streamed process ends it`: program prints `started` then sleeps 60 s. Run `stream` on a thread; once `started` arrived, interrupt the thread; assert the thread ends within 10 s with `InterruptedException` and the process (`ProcessHandle` captured via a line the program prints with `ProcessHandle.current().pid()`) is no longer alive within 10 s.
4. `tools/YtDlpGate.kt` (jvmMain):
   ```kotlin
   /** Keeps downloads and "Check for update" from using yt-dlp at the same time: an update deletes the copy it replaces. */
   class YtDlpGate {
       fun tryStartDownload(): Boolean   // false while an update runs
       fun endDownload()
       fun tryStartUpdate(): Boolean     // false while any download runs (or another update)
       fun endUpdate()
       val downloading: Boolean
   }
   ```
   `@Synchronized` methods, a download counter and an updating flag. `YtDlpGateTest`: update refused during a download and allowed after `endDownload`; download refused during an update; two downloads at once are fine.
5. `ToolMessages.UPDATE_WHILE_DOWNLOADING = "VODs are downloading. Pause them or wait until they finish, then try again"` (used as a `Failed` reason, so no final period).

### Task 3 — Download logic (pure, commonMain)

1. `download/YtDlpProgress.kt`:
   ```kotlin
   /** [totalBytes], [bytesPerSecond], [secondsLeft] are null when yt-dlp doesn't know them. */
   data class DownloadProgress(val downloadedBytes: Long, val totalBytes: Long?, val bytesPerSecond: Long?, val secondsLeft: Long?) {
       /** 0..1, or null when the total is unknown. Never above 1. */
       val fraction: Double?
   }
   object YtDlpProgress {
       const val PREFIX = "fgc-progress"
       val TEMPLATE = "download:$PREFIX %(progress.downloaded_bytes)s %(progress.total_bytes)s %(progress.total_bytes_estimate)s %(progress.speed)s %(progress.eta)s"
       /** Null for any line that isn't one of ours. */
       fun parse(line: String): DownloadProgress?
   }
   ```
   Tests (`YtDlpProgressTest`): `fgc-progress 52428800 NA 1503238553.6 12582912.5 116` → (52428800, 1503238553, 12582912, 116); `total_bytes` preferred over the estimate; all `NA` except downloaded → nulls; `[download] Destination: x` → null; downloaded `NA` → null; fraction 0.5 for 50/100 and capped at 1.0 when downloaded > estimate; a line with leading spaces still parses.
2. `download/YtDlpCommand.kt`:
   ```kotlin
   object YtDlpCommand {
       fun url(vodId: String) = "https://www.twitch.tv/videos/$vodId"
       fun fileName(vodId: String) = "$vodId.mp4"
       /** [vodsDir]: the project's `vods` folder. [ffmpegDir]: folder holding the bundled ffmpeg and ffprobe. */
       fun download(ytDlp: String, ffmpegDir: String, vodsDir: String, vodId: String): List<String>
   }
   ```
   Exact list: `[ytDlp, "--ignore-config", "--no-playlist", "--newline", "--progress-template", YtDlpProgress.TEMPLATE, "-f", "best", "--continue", "--abort-on-unavailable-fragments", "--fragment-retries", "10", "--retry-sleep", "fragment:exp=1:20", "--ffmpeg-location", ffmpegDir, "-P", vodsDir, "-o", "<id>.mp4", url]`. Test asserts the whole list, and that it never contains `--no-part` or `--no-continue`.
3. `tools/YtDlpErrors.kt` additions (case-insensitive, whitespace-normalised like `looksOutdated`):
   - `subscribersOnly(output)`: `"subscriber-only content"`, `"vod_manifest_restricted"`, `"unauthorized_entitlements"`.
   - `unavailable(output)`: regex `video \S+ does not exist`, `"http error 404"`, `"http error 410"`.
   - `connectionLost(output)`: `"unable to download video data"`, `"unable to download webpage"`, `"unable to download json"`, `"unable to download m3u8"`, `"connection reset"`, `"connection refused"`, `"connection aborted"`, `"timed out"`, `"temporary failure in name resolution"`, `"name or service not known"`, `"nodename nor servname"`, `"getaddrinfo failed"`, `"failed to resolve"`, `"network is unreachable"`, `"no route to host"`, `"remote end closed connection"`, `"giving up after"`.
   - `errorReason(output): String?`: the last line starting with `ERROR:`; drop `ERROR:`, a leading `[extractor] <id>: ` (regex `^\[[^\]]+\]\s+[^:]+:\s+`), everything from `; please report this issue` on, and trailing `.`/spaces. Null when there's no ERROR line.
   Tests (`YtDlpErrorsTest`) with yt-dlp's real lines: `ERROR: [twitch:vod] v2301: Video 2301 does not exist` → unavailable, reason `Video 2301 does not exist`; `ERROR: [twitch:vod] v2301: You must be logged into an account that has access to this subscriber-only content. Use --cookies-from-browser or --cookies for the authentication. …` → subscribersOnly; `ERROR: [twitch:vod] v2301: Unable to download m3u8 information: HTTP Error 404: Not Found` → unavailable (checked before connectionLost by callers); `ERROR: unable to download video data: <urlopen error [Errno 8] nodename nor servname provided, or not known>` → connectionLost; `ERROR: fragment 12 not found, unable to continue` → none of them; `ERROR: [twitch:vod] v2301: Unable to extract foo; please report this issue on  https://github.com/yt-dlp/yt-dlp/issues?q= , filling out the appropriate issue template. Confirm you are on the latest version using  yt-dlp -U` → reason `Unable to extract foo`, and `looksOutdated` stays true.
4. `download/DiskEstimate.kt`:
   ```kotlin
   object DiskEstimate {
       /** ≈3 GB per hour at 1080p60 (design, Constraints). */
       const val BYTES_PER_HOUR = 3_000_000_000L
       fun bytesFor(lengthMillis: Long): Long = lengthMillis * (BYTES_PER_HOUR / 1000) / 3_600   // exact integer math, no overflow for 100 h
       /** Free space needed to download [vods]; [partialBytes] = bytes already on disk for a VOD id. */
       fun needed(vods: List<Vod>, partialBytes: (String) -> Long): Long
       fun check(neededBytes: Long, freeBytes: Long): DiskCheck
   }
   sealed interface DiskCheck { data object Enough : DiskCheck; data class NotEnough(val neededBytes: Long, val freeBytes: Long) : DiskCheck }
   ```
   `needed` = Σ max(0, bytesFor(len) − partial) + max bytesFor(len) (0 for an empty list). Tests: 1 h → 3_000_000_000; two VODs 1 h and 2 h with 1 GB partial on the second → 3 + (6−1) + 6 = 14 GB; partial larger than the estimate counts 0; empty → 0; `check(10, 10)` is Enough, `check(11, 10)` NotEnough(11, 10).
5. `download/DownloadMessages.kt` (no `String.format`, no locale; integer math with one decimal):
   - `DOWNLOAD = "Download"`, `DOWNLOAD_ALL = "Download all"`, `PAUSE = "Pause"`, `RESUME = "Resume"`, `TRY_AGAIN = "Try again"`, `CANCEL = "Cancel download"`.
   - `NOT_DOWNLOADED = "Not downloaded yet"`, `WAITING = "Waiting for the other downloads to finish"`, `STARTING = "Starting the download…"`, `CHECKING = "Checking the downloaded video…"`, `PAUSED = "Paused. Resume continues where it stopped."`, `INTERRUPTED = "The last download didn't finish. Try again continues where it stopped."`.
   - `EXPIRED = "Twitch no longer has this VOD: it has expired or was deleted, so it can't be downloaded."`
   - `SUBSCRIBERS_ONLY = "Twitch only lets subscribers watch this VOD, so the app can't download it. Make the channel's past broadcasts visible to everyone on Twitch, then try again."`
   - `RETRYING = "The connection to Twitch was lost. Trying again in 30 seconds…"`, `CONNECTION_LOST = "The connection to Twitch was lost. Check your internet connection, then click Try again. The download continues where it stopped."`
   - `UPDATING_YT_DLP = "yt-dlp is being updated. Try again in a moment."`
   - `CLOSE_HINT = "Downloads pause while the project is closed and continue when you open it again."`
   - `TOOLS_CHECKING = "The app is still checking its video tools. Try again in a moment."`
   - `DISK_TITLE = "Not enough free disk space"`, `DISK_ANYWAY = "Download anyway"`, `DISK_CANCEL = "Cancel"`, `fun diskWarning(c: DiskCheck.NotEnough) = "These downloads need about ${gb(needed)}, but only ${gb(free)} is free on this disk. Free up space or download fewer VODs."`
   - `fun failed(reason: String) = "Download failed: $reason."` (only for unexpected exceptions; yt-dlp failures use `ToolMessages.downloadFailed`).
   - `fun size(bytes)`: < 1 GB → `"812.4 MB"`, else `"2.9 GB"` (decimal units, 1 decimal, rounded down). `fun speed(bps) = size + "/s"`. `fun timeLeft(seconds)`: < 60 → `"Less than a minute left"`, < 1 h → `"About 5 min left"`, else `"About 2 h 5 min left"`.
   - `fun progress(p: DownloadProgress)`: parts joined with `" · "`: `"42%"` (only with a total; rounded down), `"1.2 GB of 2.9 GB"` (or `"1.2 GB"` without total), speed when known, time left when known. E.g. `"42% · 1.2 GB of 2.9 GB · 12.5 MB/s · About 5 min left"`.
   - `fun downloaded(media: MediaInfo?)`: `"Downloaded · 2:32:11 · 1920×1080, 60 fps"`; length via `VodMessages.length`, fps from `frameRate` "num/den": whole when it divides, else two decimals rounded down (`30000/1001` → `29.97 fps`); without video → `"Downloaded · 2:32:11"`; null media → `"Downloaded"`.
   Tests in `DownloadMessagesTest` for each formatter with the boundary values (999_999_999 B, 1_000_000_000 B, 59 s, 60 s, 3599 s, 3600 s, 7_500 s).
6. `download/DownloadStatus.kt`:
   ```kotlin
   enum class DownloadAction { DOWNLOAD, PAUSE, RESUME, TRY_AGAIN, CANCEL }
   /** What a VOD row shows about its download. [progress]: null = no bar; NaN = bar without a known amount. */
   data class DownloadStatusView(val text: String, val problem: Boolean, val progress: Float?, val actions: List<DownloadAction>)
   object DownloadStatus { fun of(vod: Vod, live: LiveDownload?): DownloadStatusView }
   ```
   | `vod.download` / `live` | text | problem | progress | actions |
   |---|---|---|---|---|
   | NOT_STARTED | NOT_DOWNLOADED | no | null | DOWNLOAD |
   | DOWNLOADING, live null or Waiting | WAITING | no | null | PAUSE, CANCEL |
   | DOWNLOADING, Starting | STARTING | no | NaN | PAUSE, CANCEL |
   | DOWNLOADING, Running(p) | progress(p) | no | fraction or NaN | PAUSE, CANCEL |
   | DOWNLOADING, Checking | CHECKING | no | NaN | none |
   | DOWNLOADING, Retrying | RETRYING | yes | null | PAUSE, CANCEL |
   | PAUSED | PAUSED | no | null | RESUME, CANCEL |
   | FAILED, Problem(msg) | msg | yes | null | TRY_AGAIN, CANCEL |
   | FAILED, otherwise | INTERRUPTED | yes | null | TRY_AGAIN, CANCEL |
   | DONE | downloaded(media) | no | null | none |
   | EXPIRED | EXPIRED | yes | null | TRY_AGAIN |
   `DownloadStatusTest` covers every row. Also `fun startable(vod) = vod.download in {NOT_STARTED, PAUSED, FAILED}` used by "Download all".
7. `download/MediaProbe.kt`:
   ```kotlin
   object MediaProbe {
       fun infoCommand(ffprobe: String, file: String): List<String>
       fun keyframesCommand(ffprobe: String, file: String): List<String>
       /** Null when there's no JSON object or no readable duration. Text outside the outermost {…} is ignored. */
       fun parseInfo(output: String): MediaInfo?
       /** "1.000000,K__" → 1_000_000; null for non-key packets and unreadable times ("N/A"). */
       fun keyframeMicros(line: String): Long?
       /** "3.000000" → 3_000_000, "12.5" → 12_500_000, "-0.021333" → -21_333; null if not a plain decimal. More than 6 decimals are cut. */
       fun micros(decimal: String): Long?
   }
   ```
   Commands exactly as in "ffprobe calls". `MediaProbeTest` uses the real output above → `MediaInfo(3000, VideoSettings("h264", 320, 180, "30/1", "yuv420p"), AudioSettings("aac", 48000, 2))`; no audio stream → `audio = null`; a warning line before the JSON still parses; garbage → null; keyframe lines from above.

### Task 4 — The download queue (commonMain)

`download/DownloadQueue.kt`:

```kotlin
/** What a VOD's download is doing right now. Memory only; project.json keeps DownloadState. */
sealed interface LiveDownload {
    data object Waiting : LiveDownload
    data object Starting : LiveDownload
    data class Running(val progress: DownloadProgress) : LiveDownload
    data object Checking : LiveDownload
    data object Retrying : LiveDownload
    data class Problem(val message: String) : LiveDownload
}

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
 */
class DownloadQueue(
    private val scope: CoroutineScope,
    val folder: String,
    private val fetcher: VodFetcher,
    private val project: () -> Project,
    private val change: ((Project) -> Project) -> Unit,
    private val retryDelay: Duration = 30.seconds,
    private val autoRetries: Int = 3,
) {
    val live: StateFlow<Map<String, LiveDownload>>
    /** True while a download is running or waiting. */
    val busy: Boolean
    fun download(ids: Collection<String>)   // startable (NOT_STARTED, PAUSED, FAILED, EXPIRED) → DOWNLOADING; clears their Problem; starts the worker
    fun pause(id: String)                   // DOWNLOADING → PAUSED; stops it if running; next one starts
    fun cancel(id: String)                  // DOWNLOADING/PAUSED/FAILED → NOT_STARTED (localFile null, media null); stops it, then fetcher.discard (on Dispatchers.IO / Default) after the stop completed
    fun resumePending()                     // starts the worker for VODs already DOWNLOADING (project just opened)
    fun sync()                              // after the VOD list changed: stops the running one if it's gone or no longer DOWNLOADING
    fun stop()                              // project closing: stops the running one, keeps every state as is
}
```

Worker (one coroutine at a time, launched in `scope`): loop { next = first VOD in `project().vods` with `DOWNLOADING`, or end; set live[id] = Starting; result = fetcher.fetch(...) with onProgress → live[id] = Running(p) (from any thread: update the StateFlow atomically) and resets the auto-retry count; onChecking → Checking; then:
- Done → `change { vods: that id → copy(download = DONE, localFile, media, lengthMillis = media.durationMillis) }`, live removes id.
- Unavailable → EXPIRED, live removes id.
- SubscribersOnly → FAILED, live = Problem(SUBSCRIBERS_ONLY).
- ConnectionLost → if retries used < autoRetries: live = Retrying, `delay(retryDelay)`, retries++, same VOD again; else FAILED + Problem(CONNECTION_LOST).
- Failed(m) → FAILED + Problem(m).
- An exception other than CancellationException → FAILED + Problem(DownloadMessages.failed(message)).
Waiting VODs (DOWNLOADING, not running) show as `Waiting` in `live`. A result for a VOD that was removed or paused/cancelled meanwhile is ignored.

`DownloadQueueTest` (kotlinx-coroutines-test `runTest`, `backgroundScope` or `TestScope` as `scope`; fake fetcher with per-VOD scripted results and a `CompletableDeferred` gate to hold a fetch "running"):
- `downloads one vod at a time in project order and records the result` — 2 VODs; fetch order [a, b]; b waits while a runs; after both: DONE, `localFile = "vods/a.mp4"`, media set, `lengthMillis` = media duration (was the live-picked 1_000, file says 5_000).
- `progress shows while running` — live[a] is Running(p) after onProgress.
- `pause stops the running download and starts the next` — a PAUSED, its fetch cancelled, b starts; no discard.
- `resume puts a paused vod back in line` — download([a]) after pause → DOWNLOADING and fetched again.
- `cancel stops the download and deletes its files` — NOT_STARTED, discard called once, only after the fetch coroutine finished.
- `an expired vod is marked expired`; `a subscriber-only vod fails with its message`; `a yt-dlp failure shows its message`.
- `a lost connection retries by itself, then waits for the user` — ConnectionLost 4× → 3 retries with 30 s virtual delay each, Retrying shown in between, then FAILED + CONNECTION_LOST; with progress in between the count resets.
- `stop keeps unfinished downloads for next time` — running fetch cancelled, state stays DOWNLOADING, nothing discarded.
- `resume pending restarts unfinished downloads`.
- `removing a downloading vod stops it` — project changed without it + `sync()` → fetch cancelled, next starts.

### Task 5 — Real fetcher, keyframe cache, disk space (jvmMain)

1. `download/KeyframeCache.kt`:
   ```kotlin
   object KeyframeCache {
       fun file(projectFolder: Path, vodId: String): Path = projectFolder.resolve("cache").resolve("$vodId.keyframes.txt")
       fun write(projectFolder: Path, vodId: String, micros: List<Long>)   // creates cache/, temp file + ATOMIC_MOVE
       fun read(projectFolder: Path, vodId: String): List<Long>?          // null when missing or unreadable
   }
   ```
   `KeyframeCacheTest`: round trip; exact file text `"0\n1000000\n2000000\n"`; missing → null; no temp files left behind.
2. `download/FileStoreDiskSpace.kt`: `object FileStoreDiskSpace : DiskSpace` → `Files.getFileStore(Path.of(folder)).usableSpace`. One test: positive for a temp dir.
3. `download/YtDlpVodFetcher.kt`:
   ```kotlin
   /** Paths of the tools a download needs. [ffmpegDir] holds ffmpeg and ffprobe. */
   data class DownloadTools(val ytDlp: String, val ffmpegDir: String, val ffprobe: String)

   class YtDlpVodFetcher(
       private val tools: () -> DownloadTools?,     // asked at every download, so an updated yt-dlp is used
       private val runner: ProcessRunner,
       private val gate: YtDlpGate,
   ) : VodFetcher
   ```
   `fetch`: tools null → `Failed(ToolMessages.stepBlocked(VideoTool.YT_DLP, ToolStatus.Missing("video tools folder not found")))`. `gate.tryStartDownload()` false → `Failed(DownloadMessages.UPDATING_YT_DLP)`; otherwise `endDownload()` in `finally`. Create `<folder>/vods`. `runInterruptible(Dispatchers.IO) { runner.stream(YtDlpCommand.download(...)) { line -> YtDlpProgress.parse(line)?.let(onProgress) ?: keep line (last 200) } }`. Exit ≠ 0 → classify the kept output: subscribersOnly → SubscribersOnly; unavailable → Unavailable; connectionLost → ConnectionLost; else `Failed(ToolMessages.downloadFailed(YtDlpErrors.errorReason(out) ?: "yt-dlp stopped with error code $code", out))`. Exit 0 but no `vods/<id>.mp4` → `Failed(ToolMessages.downloadFailed("yt-dlp finished but saved no video", out))`. Then `onChecking()`, info probe via `runner.stream(MediaProbe.infoCommand(...))` collecting lines; `parseInfo` null → `Failed(DownloadMessages.failed("the downloaded video couldn't be read"))`; keyframes via `runner.stream(MediaProbe.keyframesCommand(...))` mapping `keyframeMicros`, sorted; empty → same failure; `KeyframeCache.write`. Return `Done("vods/<id>.mp4", media)`.
   `discard`: delete every regular file in `<folder>/vods` whose name starts with `"$vodId."`, and the keyframe cache file. `partialBytes`: size of `vods/<id>.mp4.part`, else 0.
   `YtDlpVodFetcherTest` (temp project folder; fake `ProcessRunner` object overriding `stream`, dispatching on the program path; the fake "yt-dlp" prints scripted lines and creates `vods/<id>.mp4`; the fake "ffprobe" answers with the real output captured above):
   - `a finished download is probed and its keyframes cached` — command passed equals `YtDlpCommand.download(...)`; progress lines reach `onProgress`, others don't; Done("vods/2301.mp4", media as above); cache file holds 0,1000000,2000000; `onChecking` called once before the probes.
   - `an expired vod` (exit 1, `ERROR: [twitch:vod] v2301: Video 2301 does not exist`) → Unavailable; `a subscriber-only vod` → SubscribersOnly; `a lost connection` → ConnectionLost; `outdated yt-dlp shows the update hint` → Failed whose message equals `ToolMessages.downloadFailed("Unable to extract foo", output)` and contains `ToolMessages.OUTDATED_HINT`.
   - `no tools` → Failed with the stepBlocked text; `does not start while yt-dlp is being updated` (gate held by an update) → Failed(UPDATING_YT_DLP), runner never called; the gate is released after a fetch (an update can start afterwards).
   - `cancelling stops yt-dlp` — fake stream blocks until interrupted; cancel the coroutine → fetch ends with CancellationException, the fake saw the interrupt, gate released.
   - `discard deletes the vod's files only` — files `2301.mp4.part`, `2301.mp4.part.ytdl`, `2301.temp.mp4`, `23011.mp4`, cache → only 2301's files and cache gone; `partialBytes` = size of `2301.mp4.part`.
4. `app/src/jvmTest/.../BundledVideoToolsTest.kt`: add `bundled ffprobe reads a generated video` — skipped without `videotools.dir` like the existing test; with the bundled ffmpeg make the 3 s fixture (`testsrc=size=320x180:rate=30`, `sine=frequency=440:sample_rate=48000`, `-t 3 -c:v mpeg4 -g 30 -c:a aac -ac 2`, mp4 into a temp dir; use `mpeg4` because the bundled build may lack libx264), run `MediaProbe.infoCommand` / `keyframesCommand` with the bundled ffprobe through `SystemProcessRunner().stream`, assert duration 3000 ms (allow 2990..3100: AAC padding), 320×180, `30/1`, audio 48000 / 2, keyframes `[0, 1000000, 2000000]`.

### Task 6 — App

1. `DownloadStatusRow.kt`:
   - `@Composable fun DownloadStatusRow(status: DownloadStatusView, onAction: (DownloadAction) -> Unit, modifier: Modifier = Modifier)`: the text (error colour when `problem`), a `LinearProgressIndicator` (determinate with `progress`, indeterminate when NaN, none when null), and one small button per action (`OutlinedButton`; label from `DownloadMessages`; `DOWNLOAD`/`RESUME`/`TRY_AGAIN` as `Button`).
   - `@Composable fun DiskSpaceWarning(message: String, onDownloadAnyway: () -> Unit, onCancel: () -> Unit)`: `AlertDialog`, title `DISK_TITLE`, confirm `DISK_ANYWAY`, dismiss `DISK_CANCEL`.
2. `ProjectScreen`: new parameters (defaults keep every existing call compiling):
   ```kotlin
   downloads: Map<String, DownloadStatusView> = emptyMap(),
   onDownloadAction: (vodId: String, DownloadAction) -> Unit = { _, _ -> },
   onDownloadAll: (() -> Unit)? = null,       // null hides "Download all"
   downloadNotice: String? = null,            // e.g. a missing tool, shown in the error colour
   showCloseHint: Boolean = false,            // DownloadMessages.CLOSE_HINT
   diskWarning: String? = null,
   onDiskWarningAnswer: (downloadAnyway: Boolean) -> Unit = {},
   ```
   In the VODs section each picked row becomes a `Column(testTag "picked-<id>")` with the `VodRowView` and below it, indented to the text column, `DownloadStatusRow(testTag "download-<id>")` when `downloads` has the id. Above the "Change VODs" button: "Download all" (when `onDownloadAll != null`), the notice, the close hint. The dialog when `diskWarning != null`.
   `ProjectScreenTest`: `shows each vod's download status and its buttons` (Running row shows the progress text, Pause and Cancel download; clicking Pause calls back with (id, PAUSE)); `download all calls back`; `shows the disk warning and its answers`.
3. `AppRoot`: new parameters `fetcher: VodFetcher? = null`, `diskSpace: DiskSpace = DiskSpace { Long.MAX_VALUE }`, `ytDlpGate: YtDlpGate? = null`.
   - State: `queue: DownloadQueue?`, `downloadNotice`, `pendingDownload: List<String>?` + `diskWarning: String?`.
   - `startSession`: create the queue when `fetcher != null` with `change = { f -> if (session === open) { project = project?.let(f); saveChange(open, f) } }` and `project = { project ?: opened }`. `LaunchedEffect(queue, tools)`: when tools are ready (`require` for YT_DLP, FFMPEG, FFPROBE succeeds) call `queue.resumePending()`; when the report is there but not ready and some VOD is DOWNLOADING, set `downloadNotice` to the `VideoToolUnavailableException` message.
   - `live` collected with `collectAsState`; `downloads = current.vods.associate { it.id to DownloadStatus.of(it, live[it.id]) }`.
   - Starting (DOWNLOAD / RESUME / TRY_AGAIN on a row, or Download all = every `startable` VOD): tools null → notice `TOOLS_CHECKING`; a required tool not ready → notice = its message; else on `Dispatchers.IO` compute `DiskEstimate.needed(vods that are DOWNLOADING or requested, fetcher::partialBytes)` and `diskSpace.freeBytes(folder)`; Enough → `queue.download(ids)`; NotEnough → show the warning; "Download anyway" → `queue.download(ids)`; "Cancel" → nothing. `PAUSE` → `queue.pause`, `CANCEL` → `queue.cancel`.
   - `onDownloadAll` non-null when any VOD is startable. `showCloseHint` when any VOD is DOWNLOADING.
   - Close project → `queue?.stop()`, `queue = null`, notice cleared. Picker save → after the project change, `queue?.sync()`.
   - Settings "Check for update": when `ytDlpGate` is given, the update lambda is wrapped: `if (!gate.tryStartUpdate()) Done(Failed(ToolMessages.UPDATE_WHILE_DOWNLOADING))` else run and `endUpdate()` in finally. (Put the wrapping in `Main.kt` around `updater.update` instead if simpler — the gate must be the same instance the fetcher uses.)
   - `AppRootTest` (fake `VodFetcher` with scripted results / held fetches, `VideoToolsReport` with all tools Ready, `InMemoryProjectStore`): `download all downloads every vod and saves the result` (store has DONE + media); `pause, resume and cancel a download` (store states PAUSED → DOWNLOADING → NOT_STARTED, discard called); `not enough disk space warns before downloading` (DiskSpace 1 byte → dialog text; Cancel → nothing started; again + Download anyway → started); `reopening a project continues its unfinished downloads` (stored project with a DOWNLOADING VOD → fetched after open, no disk dialog); `closing the project stops its downloads` (held fetch cancelled, store still DOWNLOADING); `a missing download tool says so` (YT_DLP Missing → the stepBlocked text, nothing fetched); `an expired vod says so`.
4. `Main.kt`: one `YtDlpGate`; `YtDlpVodFetcher(tools = { downloadTools() }, SystemProcessRunner(), gate)` where `downloadTools()` builds `DownloadTools` from `VideoToolsLayout.fromSystem()?.withPreferredYtDlp(ytDlpUpdates, BuildConfig.BUNDLED_YT_DLP_VERSION)` (ytDlp = `executable(YT_DLP)`, ffmpegDir = `executable(FFMPEG).parent`, ffprobe = `executable(FFPROBE)`); pass `fetcher`, `diskSpace = FileStoreDiskSpace`, and the gate (update wrapped as above).
5. `UiSnapshots.renderDownloadScreens` (called from the test after `renderVodScreens`), same VODs/labels/now as `renderVodScreens`, plus a third VOD `Vod("2303", "Hamburg Weekly #13 – Top 8 (part 2)", "2026-11-14T18:02:40Z", 3_912_000, "https://t/2303")`:
   - `50-project-downloading.png`: 2301 DONE with media (9_131_000 ms, 1920×1080, `60/1`), 2302 DOWNLOADING + Running(DownloadProgress(1_271_000_000, 3_126_000_000, 12_582_912, 154)), 2303 DOWNLOADING + Waiting; close hint shown; thumbnails = 3.
   - `51-project-download-problems.png`: 2301 PAUSED, 2302 EXPIRED, 2303 FAILED + Problem(`ToolMessages.downloadFailed("Unable to extract video info", "please report this issue on")`); Download all shown; thumbnails = 3.
   - `52-disk-space-warning.png`: three NOT_STARTED VODs, Download all, and the dialog `diskWarning(NotEnough(43_500_000_000, 12_300_000_000))`.

### Task 7 — Docs

- `CLAUDE.md` → Code layout: one bullet "Downloads: `core/.../download` (`DownloadQueue` one VOD at a time, `VodFetcher` / `YtDlpVodFetcher` runs yt-dlp then ffprobe; files in `<project>/vods/`, keyframe lists in `<project>/cache/<id>.keyframes.txt` via `KeyframeCache`). Long-running programs use `ProcessRunner.stream`."
- README: only if it describes the main flow's steps; add "Download" there if so.

## Found while building

- `DownloadQueue` takes an `ioDispatcher` (last parameter) so tests can see `discard` run after a cancelled download has stopped.
- `LiveDownload` lives in its own file (`download/LiveDownload.kt`) because `DownloadStatus` (Task 3) needs it before the queue exists.
- The download screens are taller than the 720 px window, so `UiSnapshots.snapshot` takes a height; 50–52 render at 1000 px.
- "Check for update" is gated in `Main.kt` (around `YtDlpUpdater.update`), not in `AppRoot`, so `AppRoot` has no gate parameter.
- Real yt-dlp 2026.10.26 with the exact command, against a slow local HLS stream: killed after 6 s (686 764 bytes in `2301.mp4.part`, state in `2301.mp4.ytdl`), run again → continued at 687 788 bytes, exit 0, `FixupM3u8` wrote a real MP4 of 120.02 s with all 3600 frames. The state file is `<id>.mp4.ytdl` (not `.part.ytdl`); `discard` deletes it by its `<id>.` prefix.

## Out of scope

- From the ticket: nothing listed.
- Several downloads at once (one at a time is the design here).
- Downloads continuing while the project is closed, or in the background across projects.
- Detecting that a VOD is still live and waiting for the stream to end before downloading.
- Deleting a removed VOD's downloaded file when it is unticked in "Change VODs" (files stay; only a running download stops).
- Subscriber-only VODs: downloading with the user's Twitch sign-in.
- Using the cached keyframes (marking FGC-13, export FGC-16).
