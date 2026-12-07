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
| 3 | Video quality is unchanged from the downloaded VODs | `ExportCommandsTest.cuts copy the streams` (`-c copy`, no encoder) when the VODs share settings; `BundledExportTest` (output codec, size and frame rate = the VOD's) |
| 4 | Exporting the same project twice gives identical files | `BundledExportTest.exporting twice gives identical files` (SHA-256 of both videos and both descriptions), also with a re-encoded VOD; fixed flags in `ExportCommandsTest` |
| 5 | Export shows progress, can be cancelled, and never leaves a half-written video behind | `FfmpegVideoExportTest` (progress from ffmpeg's `out_time_us`; a failing step, a wrong length and an interrupt leave neither the video, the temp file nor the work folder); `BundledExportTest.cancelling leaves nothing behind`; `ExportSectionTest` (progress + Cancel); `AppRootTest.cancel stops the export` |
| 6 | After export, the app checks the video's length matches the sum of the matches and shows a "Show in folder" button | `FfmpegVideoExportTest.a video of the wrong length is not kept`; `AppRootTest...` (done message with the length, Show in folder opens the video's folder); snapshot 102 |
| — | Agent notes: re-encode only the minority VOD's matches with fixed settings and record it; temp name, rename when verified; tool versions in `project.json` | `ExportPlannerTest` (majority by exported length, minority re-encoded, target must be H.264/AAC); `AppRootTest` (stored `toolVersions`, `lastExport.reencodedVods`); `ProjectJsonTest` (schema 5) |

## Approach

### Decisions

1. **Which matches:** exactly `DescriptionBuilder.build(project).chapters` (same filter as FGC-15), in that order, so the video and its chapters always agree. Nothing to export → the button is disabled with a reason.
2. **Cut points.** Each stored millisecond is a cut point from `CutPoints`: a keyframe rounded down, the VOD's start (0) or its end. The planner finds the keyframe inside the stored millisecond (`µs / 1000 == millis`) in the VOD's keyframe list (`KeyframeCache.readOrBuild`). Start 0 with no keyframe there = from the file's start; end = the VOD's length with no keyframe there = to the file's end. Any other stored value without a keyframe → refused with the match number (only a hand-edited file).
3. **Cutting (stream copy).** One ffmpeg per match, input seeking with `-seek_timestamp 1 -ss <keyframe + 0.5 ms>` (keyframe times are absolute pts; half a millisecond past the keyframe can't fall before it through ffprobe's 6-decimal rounding and is never past the next frame). The match ends just before the end keyframe in decode order: a small ffprobe call (`-read_intervals` around the end keyframe) gives the end keyframe's dts and the dts of the packet before it; `-t` = their midpoint − seek point. Found by experiment on a Twitch-like fixture (B-frames, video starting 21 ms after audio): exactly the match's frames, no frame of the end keyframe's GOP.
4. **Pieces as MPEG-TS, joined into MP4.** Each match goes to `<project>/cache/export-<random>/NNN.ts`; the concat demuxer joins them with `-c copy` into the MP4. MP4 pieces drifted audio 33 ms per join in the experiment; TS pieces keep sync within 1 ms.
5. **Fixed flags** on every ffmpeg run: `-map 0:v:0 -map 0:a:0 -map_metadata -1 -map_chapters -1 -fflags +bitexact -flags:v +bitexact -flags:a +bitexact`; the join adds `-movflags +faststart`. Same project + files + tools → same bytes (tested).
6. **Different VOD settings.** Settings key per VOD = its `MediaInfo.video` + `.audio` (codec, size, frame rate, pixel format; codec, sample rate, channels). The key covering the most exported match time wins (tie: the one used first); matches from VODs with another key are re-encoded to it. The bundled ffmpeg (Bytedeco, LGPL) has **no x264**, so re-encoding uses its **OpenH264** encoder with fixed settings: `-noaccurate_seek`, `-vf scale=W:H,fps=R,format=PIX`, `-c:v libopenh264 -threads 1 -b:v 6M -g <2 s of frames>`, `-c:a aac -b:a 160k -ar R -ac C`; `-t` = match length − 1.5 ms (excludes the end keyframe). Deterministic in the experiment (two runs, same hash) and the joined file decodes cleanly. Winner not H.264 + AAC → refused (Twitch always gives H.264 + AAC).
7. **Never half-written.** The joined video is written as `.<name>.mp4.part` in the chosen folder, its length checked with ffprobe, the description written (temp + move), then the video moved to `<name>.mp4` (replacing an earlier export of the same title). The work folder and the `.part` file are deleted in `finally`, so a failure, a wrong length or Cancel leaves nothing new behind.
8. **Length check:** `|ffprobe duration − sum of match lengths| ≤ 500 ms + 100 ms × matches` (each TS piece may carry a few audio frames more than its video). Outside → failed, nothing kept.
9. **Names:** title = `Project.exportTitle`, or the project name when blank; file base = `ProjectNames.folderName(title)` (safe on macOS and Windows), `"export"` if nothing usable is left.
10. **Progress:** ffmpeg `-progress pipe:1 -nostats`; `out_time_us` lines. Cutting is the first 90 % (by match time), joining the next 10 %, then "Checking the video…".
11. **Cancel:** the export runs in `runInterruptible(Dispatchers.IO)`; Cancel cancels the job, `ProcessRunner.stream` stops ffmpeg, cleanup runs. Closing the project cancels a running export too.
12. **Tools:** `AppRoot` calls `VideoToolsReport.require(FFMPEG)` and `require(FFPROBE)` before starting; their versions go into the request and, after a successful export, into `Project.toolVersions` (`[{"tool":"ffmpeg",…},{"tool":"ffprobe",…}]`).
13. **Model change (schema 5):** `Project.lastExport: ExportRecord? = null`, `ExportRecord(video: String, lengthMillis: Long, reencodedVods: List<String> = emptyList())`. Saved after each successful export with the title typed.
14. **UI:** an **Export** section on the project screen under the description: title field (placeholder = project name), "Save locally" (disabled with the reason until every VOD is downloaded and there's a match), then while running a progress bar, step text and Cancel; when done "Saved <file>. It is <length> long, the same as its N matches." + **Show in folder**; failures in the error colour. "Show in folder" goes through `FolderOpener` (fake in tests): reveals the file on macOS, opens its folder elsewhere.

### Code

core `commonMain`, package `de.fgchamburg.vodhelper.core.export`:
- `ExportPlan.kt`: `ExportSegment`, `MediaTarget`, `ExportPlan`, `PlanResult`, `ExportPlanner.plan(project, keyframes: (vodId) -> List<Long>?)`.
- `ExportCommands.kt`: `seconds`, `cut`, `packets`, `copyLimitMicros`, `reencodeLimitMicros`, `concatList`, `join`, `progressMicros`, `lengthMatches`.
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
