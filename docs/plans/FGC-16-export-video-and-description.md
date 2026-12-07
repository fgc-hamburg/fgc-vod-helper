# FGC-16: Export the video and description to a folder — Plan

**Ticket:** FGC-16 — Export the video and description to a folder — https://linear.app/xunfosechunfos/issue/FGC-16/export-the-video-and-description-to-a-folder

**Goal:** From the project screen the user reviews the export title and the description, picks "Save locally" and a folder, and gets `<title>.mp4` (every match in order, nothing in between, cut without re-encoding) and `<title>-description.txt`. Export shows progress, can be cancelled, never leaves a half-written video, checks the video's length and offers "Show in folder".

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`: "Main flow" step 6, "Cutting", "Determinism", "Project file" (tool versions of the last export), "Parts → Exporter".

**Base:** main with FGC-12 to FGC-15 merged (`DescriptionBuilder`, `CutPoints`, `KeyframeCache`, `MediaInfo`).

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | The user reviews the title and description, picks "Save locally" and a folder | `ExportSectionTest` (title field, placeholder = project name, button disabled with the reason); `AppRootTest.save locally exports to the picked folder and saves the title` (folder picker called, request carries the typed title); description preview sits right above (FGC-15); snapshots 100–103 |
| 2 | The app writes `<title>.mp4` with every match in order and nothing in between, plus `<title>-description.txt` | `ExportPlannerTest` (matches in list order, same set as the description, exact keyframe per stored millisecond, VOD start / end without a keyframe); `ExportCommandsTest`; `FfmpegVideoExportTest.writes the video and the description under the title`; `BundledExportTest.exports only the matches` (real ffmpeg: frame count = sum of the matches, description text = `DescriptionBuilder`) |
| 3 | Video quality is unchanged from the downloaded VODs | `ExportCommandsTest.video pieces copy the stream` (`-c copy`, no video encoder) when the VODs share settings; `BundledExportTest` (output codec, size and frame rate = the VOD's) |
| 4 | Exporting the same project twice gives identical files | `BundledExportTest.exporting twice gives identical files` (SHA-256 of both videos and both descriptions), also with a re-encoded VOD; fixed flags in `ExportCommandsTest` |
| 5 | Export shows progress, can be cancelled, and never leaves a half-written video behind | `FfmpegVideoExportTest` (progress from ffmpeg's `out_time_us`; a failing step, a wrong length and an interrupt leave neither the video, the temp file nor the work folder); `BundledExportTest.cancelling leaves nothing behind`; `ExportSectionTest` (progress + Cancel); `AppRootTest.cancel stops the export` |
| 6 | After export, the app checks the video's length matches the sum of the matches and shows a "Show in folder" button | `FfmpegVideoExportTest.a video of the wrong length is not kept`; `AppRootTest...` (done message with the length, Show in folder opens the video's folder); snapshot 102 |
| — | Agent notes: re-encode only the minority VOD's matches with fixed settings and record it; temp name, rename when verified; tool versions in `project.json` | `ExportPlannerTest` (majority by exported length, minority re-encoded, target must be H.264/AAC); `AppRootTest` (stored `toolVersions`, `lastExport.reencodedVods`); `ProjectJsonTest` (schema 5) |

## Approach

### Decisions

1. **Which matches:** exactly `DescriptionBuilder.build(project).chapters` (same filter as FGC-15), in that order, so the video and its chapters always agree. Nothing to export → the button is disabled with a reason.
2. **Cut points.** Each stored millisecond is a cut point from `CutPoints`: a keyframe rounded down, the VOD's start (0) or its end. The planner finds the keyframe inside the stored millisecond (`µs / 1000 == millis`) in the VOD's keyframe list (`KeyframeCache.readOrBuild`). A start of 0 with no keyframe there starts at the VOD's first keyframe (nothing before it can be shown); an end equal to the VOD's length with no keyframe there runs to the file's end. Any other stored value without a keyframe is refused, naming the match (this only happens in a hand-edited file).
3. **Video and audio are cut separately** (found by experiment on a Twitch-like fixture: x264 with B-frames, video starting 21 ms after audio). Cutting both streams in one stream copy gives either 70–80 ms of extra audio per join, so chapters drift, or a 33 ms A/V offset that depends on the seek point to within microseconds. Too fragile.
   - **Video (stream copy):** one ffmpeg per match, video only, `-seek_timestamp 1 -ss <start keyframe + 0.5 ms>` (input seeking lands on that keyframe), written as MPEG-TS. It ends before the end keyframe in decode order: a small ffprobe call (`-read_intervals` around the end keyframe) gives the end keyframe's dts and the dts of the packet before it, and `-t` = their midpoint − seek point. Result: exactly the match's frames.
   - **Audio (decoded, lossless pieces):** one ffmpeg per match, audio only, `-ss <start keyframe> -t <end − start>` (decoding seeks sample-exactly), resampled to the target rate and channels, written as FLAC. A match cut to the end of its VOD has no end keyframe: its sound is cut to the written video piece's length (ffprobe `stream=duration` on the piece), because a VOD's sound and picture may end at different times and the difference would shift every later match (found in self-review).
   - **Join:** the concat demuxer joins the video pieces (copy) and the audio pieces, and the audio is encoded to AAC once (`-c:a aac -b:a 256k -threads 1`) into the MP4. In the experiment: frame count = sum of the matches, length = sum of the matches to the millisecond, A/V sync within 1 ms at every join, same SHA-256 on two runs.
   - **Trade-off:** the audio goes through one AAC encode at 256 kbit/s, above Twitch's 160 kbit/s source; the video is never re-encoded unless its settings differ (decision 6). Copying the audio too can't keep chapters and sync exact (see above).
4. **Fixed flags** on every ffmpeg run: `-nostdin -map_metadata -1 -map_chapters -1 -fflags +bitexact -flags:v +bitexact -flags:a +bitexact`, explicit `-map`; the join adds `-movflags +faststart`. Pieces live in `<project>/cache/export-work/` (cleared before and after), named `NNN.ts` / `NNN.flac`. Same project + files + tools → same bytes (tested).
5. **Progress:** ffmpeg `-progress pipe:1 -nostats`; `out_time_us` lines. Cutting is the first 90 % (video and audio of each match, by match time), joining the next 10 %, then "Checking the video…".
6. **Different VOD settings.** Video settings per VOD = its `MediaInfo.video` (codec, size, frame rate, pixel format). The settings covering the most exported match time win (tie: the ones used first); matches from VODs with other settings are re-encoded to them. Audio is always re-encoded, so its target (sample rate, channels) is chosen the same way from `MediaInfo.audio`. The bundled ffmpeg (Bytedeco, LGPL) has **no x264**, so video re-encoding uses its **OpenH264** encoder with fixed settings: `-seek_timestamp 1 -ss <start − 0.5 ms> -t <end − 0.5 ms − seek>`, `-vf scale=W:H,fps=R,format=PIX`, `-c:v libopenh264 -threads 1 -b:v 6M -g <2 s of frames>`, MPEG-TS. Deterministic in the experiment, and an x264 + OpenH264 join decodes cleanly. Winning video not H.264 → refused (Twitch always gives H.264).
7. **Never half-written.** The joined video is written as `.<name>.mp4.part` in the chosen folder and its length checked with ffprobe. Then the description is written to a temp file and moved into place, and only after that the video is moved to `<name>.mp4`, replacing an earlier export with the same title. Description first means a failed move never pairs a new video with an old description. Every ffprobe call is streamed, so Cancel stops it before cleanup (on Windows an open `.part` can't be deleted). An output folder inside the work folder is refused. The work folder and the `.part` file are deleted in `finally`, so a failure, a wrong length or Cancel leaves nothing new behind.
8. **Length check:** expected = the sum of each piece's length (end keyframe − start keyframe; the written video piece's length when a match runs to its VOD's end); `|ffprobe duration − expected| ≤ 250 ms + 5 ms × matches`. Outside → failed, nothing kept. The done message shows the length and the number of matches.
9. **Names:** title = `Project.exportTitle`, or the project name when blank; file base = `ProjectNames.folderName(title)` (safe on macOS and Windows), `"export"` if nothing usable is left.
10. **Cancel:** the export runs in `runInterruptible(Dispatchers.IO)`; Cancel cancels the job, `ProcessRunner.stream` stops ffmpeg, cleanup runs. Closing the project cancels a running export too.
11. **Tools:** `AppRoot` calls `VideoToolsReport.require(FFMPEG)` and `require(FFPROBE)` before starting; their versions go into the request and, after a successful export, into `Project.toolVersions` (`[{"tool":"ffmpeg",…},{"tool":"ffprobe",…}]`).
12. **Model change (schema 5):** `Project.lastExport: ExportRecord? = null`, `ExportRecord(video: String, lengthMillis: Long, reencodedVods: List<String> = emptyList())`. Saved after each successful export with the title typed.
13. **UI:** an **Export** section on the project screen under the description: title field (placeholder = project name), "Save locally" (disabled with the reason until every VOD is downloaded and there's a match), then while running a progress bar, step text and Cancel; when done "Saved <file>. It is <length> long, the same as its N matches." + **Show in folder**; failures in the error colour. "Show in folder" goes through `FolderOpener` (fake in tests): reveals the file on macOS, opens its folder elsewhere.

### Code

core `commonMain`, package `de.fgchamburg.vodhelper.core.export`:
- `ExportPlan.kt`: `ExportSegment`, `MediaTarget`, `ExportPlan`, `PlanResult`, `ExportPlanner.plan(project, keyframes: (vodId) -> List<Long>?)`.
- `ExportCommands.kt`: `seconds`, `videoCopy`, `videoReencode`, `audio`, `endPackets`, `copyLimitMicros`, `concatList`, `join`, `progressMicros`, `lengthMatches`.
- `VideoExport.kt`: `ExportRequest`, `ExportProgress` (+ `overall`), `ExportResult`, `fun interface VideoExport`, `ExportNames`.
- `ExportMessages.kt`.
- `Project.kt`: `ExportRecord`, `lastExport`, schema 5.

core `jvmMain`: `export/FfmpegVideoExport.kt` (`ExportTools(ffmpeg, ffprobe)`; plan, cut, join, check, rename, cleanup).

app: `ExportSection.kt`, `FolderOpener.kt`, `ProjectScreen` slot `exportSection`, `AppRoot` params `export: VideoExport? = null`, `openFolder: FolderOpener = SystemFolderOpener`, `Main` wiring.

## Steps

1. Model: `ExportRecord`, `lastExport`, schema 5; `ProjectJsonTest` updated. Commit.
2. `ExportPlanner` + `ExportPlannerTest`. Commit.
3. `ExportCommands` + `ExportCommandsTest`; `ExportNames`, `ExportMessages` tests. Commit.
4. `FfmpegVideoExport` + `FfmpegVideoExportTest` (fake runner) and `BundledExportTest` (real bundled ffmpeg, fixtures with OpenH264 + sine). Commit.
5. UI: `ExportSection`, `FolderOpener`, `ProjectScreen`, `AppRoot`, `Main`; `ExportSectionTest`, `AppRootTest`. Commit.
6. Snapshots 100–103 (`make ui-snapshots TICKET=FGC-16`). Commit.

## Out of scope

- Uploading to YouTube (upload ticket reuses `VideoExport`).
- Resuming an interrupted export (it is cancellable and cleans up; the user starts it again).
- Matches across two VODs (refused since FGC-13).
- A disk-space check before export (ffmpeg fails cleanly and nothing is kept).
