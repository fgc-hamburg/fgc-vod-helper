# FGC-12: Play the VODs as one continuous video — Plan

**Ticket:** FGC-12 — Play the VODs as one continuous video — https://linear.app/xunfosechunfos/issue/FGC-12/play-the-vods-as-one-continuous-video

**Goal:** An editor screen with a video player and one time bar covering all picked (downloaded) VODs in order. Boundaries between VODs are visible, playback continues from one VOD into the next, and the user can play, pause, click or drag the time bar, step frame by frame and jump ±5 s / ±30 s with buttons and keys. The current time shows on the time bar and as "VOD n, time".

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`: "Approaches considered → Video player inside the app" (bundled VLC engine) and "Joining the VODs" (virtual join), "Main flow" step 5 (editor: player on top, one time bar below with VOD boundaries, frame steps, ±5 s / ±30 s), "Parts → Timeline / Editor UI".

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | The editor shows a video player and one time bar covering all picked VODs in order | `TimelineTest.of builds the vods in project order from the downloaded files`; `EditorScreenTest.shows the video, the time bar and the controls`; `AppRootTest.open editor shows the player for the project's vods`; snapshot 60; Mac run (screenshot of the real player) |
| 2 | Boundaries between VODs are visible on the time bar | `TimelineTest.boundaries are where each later vod starts`; snapshot 60 (marks + "VOD 1", "VOD 2" labels) |
| 3 | Playing past the end of one VOD continues into the next | `ContinuousPlaybackTest.when a vod ends playback moves on to the next`, `…stops at the end of the last vod`; `BundledPlayerTest.plays two clips back to back` (real VLC engine, macOS + Windows CI); Mac run (gap measured) |
| 4 | Play, pause, click or drag on the time bar, step frame by frame, jump ±5 s / ±30 s with buttons and keys | `ContinuousPlaybackTest` (seek, jump, frames, play/pause); `TimelineTest` / `FrameRateTest` (frame math); `EditorScreenTest.buttons…`, `…keys…`, `…clicking the time bar seeks`, `…dragging the time bar seeks`; `BundledPlayerTest.seeks and steps frames` (real engine) |
| 5 | Current time shown on the overall time bar and as "VOD n, time" | `PlayerMessagesTest`; `EditorScreenTest.shows the overall time and the vod time` |
| 6 | Works the same on Mac and Windows | Same code on both; `BundledPlayerTest` runs on the macOS and Windows CI runners (real bundled engine); manual Mac run on a Mac satellite. **Not** run by hand on Windows (stated in the PR). |

## Approach

### Decisions not written down in the ticket (posted as a Linear comment)

1. **No vlcj.** vlcj is GPL-3.0. The app avoids GPL code (non-GPL FFmpeg build), so it calls libVLC (LGPL 2.1) directly through JNA, as the version check already does. Rendering follows the agent note: libVLC's video callbacks hand each frame (BGRA) to the app, which draws it in Compose. No AWT canvas.
2. **Editor entry:** an "Open editor" button on the project screen, under the VODs. Enabled once every picked VOD is downloaded; otherwise disabled with a line saying why.
3. **Timeline lengths** come from the downloaded file (`Vod.media.durationMillis`, falling back to `lengthMillis`).
4. **Keys:** Space play/pause; ←/→ −5/+5 s; Shift+←/→ −30/+30 s; `,` / `.` one frame back/forward (pauses first). Each has a button.
5. **Handoff:** one media player; when a VOD ends the next file is opened in the same player and keeps playing. No preloading (measure the gap on a Mac; note it in the PR).
6. **No project file change** (no schema bump). Playback position isn't saved.
7. **Times** always show as `h:mm:ss.mmm` (e.g. `0:12:34.567`), so frame steps are visible.
8. **Frames** are drawn at the video's size, capped at 1920×1080.

### Model (core, `de.fgchamburg.vodhelper.core.player`, commonMain)

- `FrameRate(num, den)`: `frameAt(offsetMillis)` = the frame on screen during that millisecond = `floorDiv((offset + 1) * num, 1000 * den)`; `frameStart(index)` = `floorDiv(index * 1000 * den, num)` (the whole millisecond at or before the frame's start, so seeking there shows that frame). `frameAt(frameStart(k)) == k` for any rate under 1000 fps. `parse("60/1")`, `parse("30000/1001")`; null for `0/0`, `abc`, `60`, negative. `DEFAULT = FrameRate(30, 1)`.
- `Timeline(vods: List<TimelineVod>)`, `TimelineVod(vodId, localFile, durationMillis, frameRate)`. `starts`, `boundaries` (starts without the first), `totalMillis`, `pointAt(global)` → `TimelinePoint(vodIndex, offsetMillis)` (a boundary belongs to the VOD starting there; `totalMillis` → last VOD at its duration; clamped), `globalOf(point)`, `nextFrame(global)`, `previousFrame(global)` (cross VOD boundaries; stay put at the very start/end). `Timeline.of(vods: List<Vod>): Timeline?` — null when empty or any VOD isn't `DONE` with a `localFile`.
- `VodPlayer` interface: one media player, one file at a time (libVLC in the app, a fake in tests).
- `ContinuousPlayback(timeline, resolve: (localFile) -> String, player)`: keeps the global position. Opens the right VOD for a seek, follows the player's time while playing, ignores stale player times right after a seek, moves on to the next VOD when one ends, stops at the end. `state: PlaybackState(positionMillis, playing)`.
- `PlayerMessages`: user-facing texts and time formatting.

### Player (app, jvmMain)

- `LibVlc` (JNA interface) + `LibVlcPlayer : VodPlayer`: loads the bundled libvlccore/libvlc by path, sets `VLC_PLUGIN_PATH` on macOS, `libvlc_new` with fixed args, video format + lock/unlock/display callbacks (RV32 → Skia `Image`, handed to the UI thread, which closes the frame it replaces). Opens files with `:start-time` / `:start-paused`. `timeMillis` / `ended` are read from libVLC (polled).
- `EditorSession`: runs every `ContinuousPlayback` call on one background thread, ticks it every 33 ms and publishes `PlaybackState` as a `StateFlow`.

## Steps

### Task 1 — core timeline model (subagent)

Files (all new, test-first):
- `core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/player/FrameRate.kt`
- `core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/player/Timeline.kt`
- `core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/player/VodPlayer.kt` (exists already; don't change)
- `core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/player/ContinuousPlayback.kt`
- `core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/player/PlayerMessages.kt`
- `core/src/commonTest/kotlin/de/fgchamburg/vodhelper/core/player/{FrameRateTest,TimelineTest,ContinuousPlaybackTest,PlayerMessagesTest,FakeVodPlayer}.kt`

```kotlin
data class FrameRate(val num: Long, val den: Long) {
    fun frameAt(offsetMillis: Long): Long
    fun frameStart(index: Long): Long
    companion object { val DEFAULT: FrameRate; fun parse(text: String): FrameRate? }
}

data class TimelineVod(val vodId: String, val localFile: String, val durationMillis: Long, val frameRate: FrameRate)
data class TimelinePoint(val vodIndex: Int, val offsetMillis: Long)

class Timeline(val vods: List<TimelineVod>) {          // require non-empty, every duration > 0
    val starts: List<Long>; val boundaries: List<Long>; val totalMillis: Long
    fun clamp(global: Long): Long
    fun pointAt(global: Long): TimelinePoint
    fun globalOf(point: TimelinePoint): Long             // offset clamped to 0..duration
    fun nextFrame(global: Long): Long
    fun previousFrame(global: Long): Long
    companion object { fun of(vods: List<Vod>): Timeline? }  // frameRate = media.video?.frameRate parsed, else DEFAULT
}
```

`nextFrame`: point p, rate r of p's VOD, k = r.frameAt(p.offset), t = r.frameStart(k + 1). If t < duration → `starts[i] + t`. Else, if a next VOD exists → `starts[i + 1]`; else return `global` unchanged.
`previousFrame`: if k ≥ 1 → `starts[i] + r.frameStart(k - 1)`. Else (k == 0): first VOD → 0; otherwise the previous VOD's last frame: its rate r', n = r'.frameAt(duration' - 1) → `starts[i - 1] + r'.frameStart(n)`.

Required test values (at least):
- FrameRate(60,1): frameStart(1)=16, frameStart(3)=50, frameAt(16)=1, frameAt(15)=0, frameAt(49)=2, frameAt(50)=3. FrameRate(30000,1001): frameStart(1)=33, frameStart(2)=66, frameStart(1000)=33366, frameAt(33)=1, frameAt(33366)=1000, frameAt(33365)=999. Property: for rates 24/1, 25/1, 30000/1001, 60/1, 120/1 and k in 0..5000, frameAt(frameStart(k)) == k.
- Timeline of durations [10_000, 4_000, 6_000]: starts [0, 10_000, 14_000], boundaries [10_000, 14_000], total 20_000; pointAt(9_999)=(0, 9_999), pointAt(10_000)=(1, 0), pointAt(13_999)=(1, 3_999), pointAt(20_000)=(2, 6_000), pointAt(-5)=(0, 0), pointAt(25_000)=(2, 6_000); globalOf((1, 500))=10_500.
- Frames across VODs with VOD 0 at 60/1 (duration 10_000) and VOD 1 at 30/1: nextFrame(9_984)=10_000 (last frame of VOD 0 is 599, start 9_983 → frameAt(9_984) = 599, frameStart(600)=10_000 ≥ duration → next VOD); previousFrame(10_000)=9_983; nextFrame(10_000)=10_033; previousFrame(0)=0; at the end of the last VOD nextFrame(total) = total and previousFrame(total) = start of its last frame.
- `Timeline.of`: keeps the given order; null if one VOD is DOWNLOADING or has no localFile; null for empty; duration from `media.durationMillis` when present (use a VOD whose `lengthMillis` differs), else `lengthMillis`; frame rate "30000/1001" parsed, missing video → DEFAULT.

`ContinuousPlayback`:

```kotlin
data class PlaybackState(val positionMillis: Long = 0, val playing: Boolean = false)

class ContinuousPlayback(private val timeline: Timeline, private val resolve: (String) -> String, private val player: VodPlayer) {
    var state: PlaybackState; private set
    fun start()                       // opens VOD 0 at 0, paused
    fun play(); fun pause(); fun togglePlay()
    fun seekTo(globalMillis: Long)    // clamped; keeps playing/paused as it was
    fun jump(deltaMillis: Long)       // seekTo(position + delta)
    fun nextFrame(); fun previousFrame()  // pause first (taking the player's time), then seek to the timeline's next/previous frame
    fun tick()                        // call every ~33 ms
}
```

Rules:
- Tracks `openIndex` (VOD open in the player). A seek inside the open VOD whose player hasn't `ended` → `player.seek(offset)`; otherwise `player.open(resolve(localFile), offset, play = playing)` and `openIndex` changes.
- Seeking to `totalMillis` (or beyond) → position = total, and playback pauses (`player.pause()` if playing).
- After any seek/open, the position is the target. While playing, `tick` ignores the player's time until it is within 1_500 ms of the target offset in the open VOD, or 30 ticks have passed; then it follows `starts[openIndex] + time.coerceIn(0, duration)`. `timeMillis == null` → keep the position.
- `tick` while paused does nothing.
- `tick` while playing and `player.ended`: not the last VOD → `open(next, 0, play = true)`, position = its start; last VOD → playing = false, position = total.
- `play()` at the end (position == total) → seek to 0 first, then play. `play()` when the open VOD has `ended` (but isn't at the end) → reopen it at the position's offset with play = true. Otherwise `player.play()`.
- `pause()` while playing → first update the position from the player (same rule as tick), then `player.pause()`.

`FakeVodPlayer` (commonTest) records calls as strings (`"open vods/b.mp4 0 play"`, `"seek 1500"`, `"play"`, `"pause"`) and has settable `timeMillis`, `ended`.

Required tests: start opens VOD 0 paused; seek inside the open VOD seeks the player; seek into another VOD opens it (paused stays paused, playing keeps playing); playing follows the player's time (offset by the VOD's start); a stale time right after a seek is ignored, then followed once close; gives up waiting after 30 ticks; when a VOD ends playback moves on to the next; stops at the end of the last VOD; play at the end starts over from 0; jump +30 s across a boundary opens the next VOD at the right offset; jump past the end clamps and pauses; jump below 0 clamps to 0; nextFrame while playing pauses and steps from the player's time; previousFrame at the start of VOD 2 goes to the last frame of VOD 1 (opening it).

`PlayerMessages`:

```kotlin
object PlayerMessages {
    const val OPEN_EDITOR = "Open editor"
    const val NOT_ALL_DOWNLOADED = "The editor opens once every VOD is downloaded."
    const val BACK = "Back to project"
    const val PLAY = "Play"; const val PAUSE = "Pause"
    const val BACK_30 = "−30 s"; const val BACK_5 = "−5 s"; const val FORWARD_5 = "+5 s"; const val FORWARD_30 = "+30 s"
    const val PREVIOUS_FRAME = "◀ Frame"; const val NEXT_FRAME = "Frame ▶"
    const val KEYS = "Keys: Space play or pause · ← / → 5 s · Shift + ← / → 30 s · , / . one frame"
    fun time(millis: Long): String               // 0 → "0:00:00.000", 754_567 → "0:12:34.567", 3_723_456 → "1:02:03.456", 36_000_000 → "10:00:00.000"; negative → treated as 0
    fun overall(positionMillis: Long, totalMillis: Long): String   // "0:12:34.567 / 4:10:00.000"
    fun vodTime(point: TimelinePoint): String    // "VOD 2, 0:12:34.567" (vodIndex + 1)
    fun vodLabel(index: Int): String             // "VOD 1" for index 0
    fun unavailable(reason: String): String      // "The video player can't start: $reason"
}
```

### Task 2 — libVLC player (main session, needs the Mac)

- `app/src/jvmMain/.../app/player/LibVlc.kt`, `LibVlcPlayer.kt`, `VideoPlayer.kt` (a `VodPlayer` with `frames: StateFlow<ImageBitmap?>`), `VideoSurface.kt`, `EditorSession.kt` (coalesces seeks so dragging doesn't queue old positions).
- libVLC ignores `:start-time` together with `:start-paused`, so `open` starts playing, waits until libVLC plays, then sets the time and pauses if asked.
- `app/src/jvmTest/.../app/BundledPlayerTest.kt` (also drives `EditorSession` across the boundary): generates two 2 s clips (`testsrc` with a frame counter, `sine`) with the bundled ffmpeg; plays across the boundary (frames keep arriving, position ends up in VOD 2), seeks, steps frames (the frame image changes and comes back), with `--aout=dummy` for headless CI. Runs in `bundledToolsTest` (filter widened to `*Bundled*Test`).
- Verified by hand on a Mac satellite with the bundled VLC.

### Task 3 — editor screen and navigation (subagent)

Already there (don't change): `core/.../player/*`, `app/.../player/*` (`VideoPlayer`, `LibVlc`, `LibVlcPlayer`, `EditorSession`, `VideoSurface`).

**`app/.../app/TimeBar.kt`** (new)

```kotlin
@Composable
fun TimeBar(timeline: Timeline, positionMillis: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier)
```

- A `Column`: a row of labels (`PlayerMessages.vodLabel(i)`, `labelSmall`) each placed at its VOD's start (use `Layout` or a `Box` with `Modifier.offset` computed from the width via `BoxWithConstraints`), then the bar (`Canvas`, height 28.dp, `testTag("time-bar")`).
- Bar drawing: each VOD's segment filled, alternating `surfaceVariant` and `surfaceVariant` blended darker (so neighbours differ); the played part (0..position) in `primary` at 35 % alpha on top; a 3.dp vertical line in `onSurface` at every `timeline.boundaries` x; the playhead as a 3.dp `primary` line across the full height.
- x ↔ time: `x = global / total * width`; `global = (x / width * total).toLong()` clamped to `0..total`.
- Input on the bar: `pointerInput(timeline) { detectTapGestures { onSeek(globalAt(it.x)) } }` and `pointerInput(timeline) { detectHorizontalDragGestures(onDragStart = { onSeek(globalAt(it.x)) }) { change, _ -> onSeek(globalAt(change.position.x)) } }`.

**`app/.../app/EditorScreen.kt`** (new)

```kotlin
@Composable
fun EditorScreen(
    projectName: String,
    timeline: Timeline,
    state: PlaybackState,
    frame: ImageBitmap?,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onJump: (deltaMillis: Long) -> Unit,
    onPreviousFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onBack: () -> Unit,
)
```

- Root `Column(fillMaxSize, padding 16.dp, spacedBy 12.dp)` with `testTag("editor")`, `focusRequester` + `focusable()` + `onPreviewKeyEvent`; `LaunchedEffect(Unit) { requester.requestFocus() }`.
- Keys (on `KeyEventType.KeyDown` only; return true when handled): `Key.Spacebar` → onTogglePlay; `Key.DirectionLeft` → onJump(if shift −30_000 else −5_000); `Key.DirectionRight` → onJump(if shift 30_000 else 5_000); `Key.Comma` → onPreviousFrame; `Key.Period` → onNextFrame.
- Top row: `OutlinedButton(onBack) { PlayerMessages.BACK }`, then `projectName` (`titleMedium`).
- `VideoSurface(frame, Modifier.fillMaxWidth().weight(1f))`.
- `TimeBar(timeline, state.positionMillis, onSeek, Modifier.fillMaxWidth())`.
- Row (SpaceBetween): `Text(PlayerMessages.overall(position, total), testTag("overall-time"))` and `Text(PlayerMessages.vodTime(timeline.pointAt(position)), testTag("vod-time"))`, both `bodyLarge` with `FontFamily.Monospace`.
- Row of buttons (centered, spacedBy 8.dp), in this order: −30 s (onJump(−30_000)), −5 s, ◀ Frame (onPreviousFrame), Play/Pause (`Button`, text `PAUSE` while `state.playing`, else `PLAY`), Frame ▶, +5 s, +30 s. The others are `OutlinedButton`. Every button gets `Modifier.focusProperties { canFocus = false }` so keys always reach the root.
- `Text(PlayerMessages.KEYS, bodySmall)`.

**`ProjectScreen.kt`**: new parameters at the end: `editorReady: Boolean = false`, `onOpenEditor: () -> Unit = {}`, `editorNotice: String? = null`. When there are VODs, under the VODs section (before `eventSection()`): `Button(onOpenEditor, enabled = editorReady, Modifier.testTag("open-editor")) { PlayerMessages.OPEN_EDITOR }`; if not ready, `Text(PlayerMessages.NOT_ALL_DOWNLOADED, bodyMedium)`; `editorNotice` in the error colour.

**`AppRoot.kt`**

- `Screen.EDITOR`. New parameter `newPlayer: (() -> VideoPlayer)? = null` (null: tests that don't need the editor; then clicking Open editor does nothing).
- State: `editor: EditorSession?`, `editorNotice: String?`, `openingEditor: Boolean`. `startSession` and project close reset `editorNotice` and close any `editor`.
- ProjectScreen gets `editorReady = Timeline.of(current.vods) != null`, `editorNotice`, `onOpenEditor`:
  1. `val timeline = Timeline.of(current.vods) ?: return`; return if `openingEditor`; return if `newPlayer == null`.
  2. `tools` null → `editorNotice = PlayerMessages.TOOLS_CHECKING` (add `const val TOOLS_CHECKING = "Checking the video tools… try again in a moment."` to `PlayerMessages`). Else `report.require(VideoTool.VLC)`; on `VideoToolUnavailableException` → `editorNotice = e.message`.
  3. `openingEditor = true`; `scope.launch`: `withContext(Dispatchers.IO) { runCatching { EditorSession(timeline, { Path.of(open.folder).resolve(it).toString() }, newPlayer()) } }`; `openingEditor = false`; if `session !== open` close the new session and stop; on success `editor = it; editorNotice = null; screen = Screen.EDITOR`; on failure `editorNotice = PlayerMessages.unavailable(it.message ?: "unknown error")`.
- `Screen.EDITOR`: collect `editor.state` and `editor.frames` with `collectAsState()`; show `EditorScreen(current.name, e.timeline, state, frame, e::togglePlay, e::seekTo, e::jump, e::previousFrame, e::nextFrame, onBack = { e.close(); editor = null; screen = Screen.PROJECT })`.

**`Main.kt`**: pass `newPlayer = { LibVlcPlayer(LibVlc.load(VideoToolsLayout.fromSystem() ?: error("the video tools folder isn't set"))) }`.

**Tests** (in `app/src/jvmTest/.../app/`; same style as the existing tests, `runComposeUiTest`):

- `FakeVideoPlayer.kt`: `VideoPlayer` recording calls in a `CopyOnWriteArrayList<String>` as `"open <file> <offset> play|paused"`, `"play"`, `"pause"`, `"seek <ms>"`, `"release"`; `timeMillis` / `ended` settable (`@Volatile`); `frames = MutableStateFlow<ImageBitmap?>(null)`.
- `EditorScreenTest.kt` with a timeline of three VODs of 600_000, 240_000, 360_000 ms (30/1) and state at 720_000 paused:
  - `shows the video, the time bar and the controls`: tags `video`, `time-bar` exist; labels "VOD 1", "VOD 2", "VOD 3"; buttons for every control.
  - `shows the overall time and the vod time`: `overall-time` = "0:12:00.000 / 0:20:00.000", `vod-time` = "VOD 2, 0:02:00.000".
  - `the play button says pause while playing`.
  - `buttons jump, step and play`: each button → the right callback/value (−30_000, −5_000, 5_000, 30_000, previous, next, toggle).
  - `keys jump, step and play`: on tag `editor`, `performKeyInput`: Space, Right (5_000), Left (−5_000), Shift+Right (30_000), Shift+Left (−30_000), Comma, Period. Also after clicking a button, Space still toggles (focus stays usable).
  - `clicking the time bar seeks`: `performTouchInput { click(center) }` → one seek within 1 % of 600_000; click at `percentOffset(0.25f, .5f)` → within 1 % of 300_000.
  - `dragging the time bar seeks`: `swipe(centerLeft, centerRight)` → several seeks, increasing, the last within 1 % of 1_200_000.
- `ProjectScreenTest`: `open editor is offered once every vod is downloaded` (enabled + click calls), `open editor waits for downloads` (disabled + NOT_ALL_DOWNLOADED shown), `editor notice is shown`.
- `AppRootTest` (project in the in-memory store with two DONE VODs `vods/a.mp4` (media 600_000) and `vods/b.mp4` (media 240_000); tools with every tool Ready):
  - `open editor plays the project's vods`: open the project, click Open editor → `vod-time` "VOD 1, 0:00:00.000", overall "… / 0:14:00.000"; fake's first call is `"open <folder>/vods/a.mp4 0 paused"` (path via `Path.of(folder).resolve`); click "+30 s" → wait until `overall-time` starts with "0:00:30.000"; click Back → project screen shows, fake's calls end with "release".
  - `the editor needs the video player`: tools with VLC `ToolStatus.Missing(...)` → after Open editor the VLC message (`ToolMessages.stepBlocked`) shows, still on the project screen.
  - `a player that can't start says why`: `newPlayer = { throw IllegalStateException("no plugins") }` → "The video player can't start: no plugins".
- `UiSnapshots.kt`: new `renderEditorScreens(outDir, projectFolder)` called at the end of the test, writing:
  - `60-editor.png`: `EditorScreen` for three VODs (9_131_000, 7_503_000, 3_912_000 ms), paused at VOD 2 + 1_234_567 ms, with a frame drawn in code: 1280×720 `BufferedImage` of eight vertical colour bars (`Color.HSBtoRGB(i / 8f, 0.6f, 0.85f)`) with a dark band at the bottom → `toComposeImageBitmap()`. No generated art.
  - `61-editor-playing.png`: same, playing, at VOD 3 + 61_000 ms.
  - `62-project-open-editor.png`: `ProjectScreen` with the three downloaded VODs (rows + `colourBars` thumbnails), `editorReady = true`. Use `height = DOWNLOADS_HEIGHT` and `thumbnails = 3`.
  - `63-project-editor-waiting.png`: one VOD still downloading (with its download row), `editorReady = false`.

## Out of scope

- Setting match marks (FGC-13), snapping to keyframes, the match list.
- Saving the playback position in the project.
- Preloading the next VOD (only if the handoff gap turns out to be a problem).
- A manual run on Windows (CI's Windows runner plays the bundled engine in `BundledPlayerTest`).
