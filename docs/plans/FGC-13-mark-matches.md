# FGC-13: Mark where each match starts and ends — Plan

**Ticket:** FGC-13 — Mark where each match starts and ends — https://linear.app/xunfosechunfos/issue/FGC-13/mark-where-each-match-starts-and-ends

**Goal:** In the editor, the user marks each match's start and end at the playhead with a button or key. Marks snap to cut points (keyframes), always widening the match, and are saved in `project.json`. Marked matches show as blocks on the time bar and in a list beside the player (start, end, length). Clicking a row jumps to the match, dragging a block's edge moves that mark, and matches can be deleted and the last changes undone. Overlapping matches and matches across two VODs are refused with an explanation.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`: "Main flow" step 5 (editor), "Cutting" (keyframes), "Project file" (matches as VOD ID + time), "Parts → Timeline / Editor UI", "Must never happen" (losing marks).

**Stacked on FGC-12** (`renatorezendecosta/fgc-12-play-the-vods-as-one-continuous`, PR #17). That branch adds `core/.../player` (`Timeline`, `TimelinePoint`, `PlayerMessages`), `EditorScreen`, `TimeBar` and `EditorSession`.

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | The user sets "match start" and "match end" at the current position with a button or key | `MarkingTest.start then end adds a snapped match`, `end without a start is refused`, `a start at the very end is refused`; `EditorScreenTest.mark buttons and keys call back`; `AppRootTest.marking a match in the editor saves it`; snapshots 70, 71; manual (Renato, macOS/Windows, real player) |
| 2 | Marks snap to a cut point, always widening the match (never trimming), and the time bar shows exactly where the cut lands | `CutPointsTest` (at or before / at or after, on a keyframe, before the first / after the last keyframe, µs → ms); `MarkingTest.start snaps back and end snaps forward`, `an end exactly on a vod boundary belongs to the earlier vod`; blocks are drawn from the snapped, saved values (`MarkingTest.blocks are the saved marks on the time bar`); snapshot 70 |
| 3 | Marked matches appear as blocks on the time bar and in a list beside the player: start, end, length | `MarkingTest.blocks…`; `MarkMessagesTest`; `EditorScreenTest.lists each match with start, end and length`; snapshot 70 |
| 4 | Clicking a match in the list jumps to it; dragging a block's edge on the time bar moves that mark | `EditorScreenTest.clicking a match jumps to its start`; `EditorScreenTest.dragging a block edge moves that mark instead of the playhead`, `a click on a block edge without moving seeks`; `AppRootTest.dragging a match edge saves on release and ignores marks pressed meanwhile`; `MarkingTest.moving an edge…` (snapped, stops at neighbours / VOD edges / its other edge, one undo step); `MarkingTest.edgeNear…` |
| 5 | The user can delete a match, and undo the last change | `MarkingTest.delete…`, `undo…` (add, delete, move; several steps; nothing to undo); `EditorScreenTest.delete and undo call back`; `AppRootTest.marking a match in the editor saves it` (delete + undo saved) |
| 6 | A match can't overlap another or run across two VODs; the app explains why | `MarkingTest.a start inside a match is refused`, `a match covering another is refused`, `a match across two vods is refused`, `an edge stops at …`; snapshot 72 |
| — | Agent notes: keyframe list from FGC-10; marks stored as (vodId, offset at keyframe); undo in memory only | `KeyframeCacheTest.readOrBuild…`; `AppRootTest.a vod without a readable keyframe list says so`; no model change (schema stays 3) |

## Approach

### Decisions not written down (posted as a Linear comment)

1. **Cut points per VOD** = VOD start (0), each keyframe from FGC-10's cache, VOD end (its duration). Start snaps back to the last cut point ≤ playhead, end forward to the first cut point ≥ playhead. On a keyframe it stays.
2. **Stored value** = `VodPosition(vodId, keyframe µs / 1000 rounded down)`, like `FrameRate.frameStart`. Export (FGC-16) finds the keyframe again as the one inside that millisecond. **No model change** (`Match` / `VodPosition` already exist): schema stays 3.
3. **Missing keyframe list**: opening the editor rebuilds it with the bundled ffprobe (same call as FGC-10) and caches it. If that fails, the editor doesn't open and says which VOD.
4. **Flow**: "Match start" (key **I**) sets a pending start (snapped), drawn on the time bar. "Match end" (key **O**) adds the match. The pending start is in memory only; leaving the editor drops it. Start again replaces it.
5. **Refused with a message**: start inside a match; end at or before the start; start and end in different VODs ("mark it as two matches"); a new match covering another. Snapping alone can't cause an overlap: every match edge is a cut point.
6. **Edge drag**: grab within 8 dp of a block edge; the edge follows the pointer, snapped live; it stops at its VOD's edges, at neighbouring matches and before its own other edge, with a message saying why. Release = one change (one undo step). A press near an edge released without moving seeks, like any click.
7. **Undo**: button + Ctrl+Z / Cmd+Z. Covers add, delete, move. Unlimited steps in memory, cleared when leaving the editor. Delete is a button per list row, no confirmation (undo exists).
8. **List**: "Match n · VOD k", start – end, length, all `h:mm:ss.mmm` on the time bar's clock. Clicking a row seeks to its start. The row holding the playhead is highlighted.
9. **Boundary rule**: a playhead exactly on a VOD boundary belongs to the next VOD for a start (as `Timeline.pointAt`) and to the previous VOD (at its end) for an end.
10. **During an edge drag** the mark keys and buttons (start, end, undo, delete) do nothing: the drag's release saves the marks from when it began plus the move, which would silently drop a change made meanwhile (found in self-review). I / O ignore Ctrl/Cmd; Shift+Cmd+Z (redo elsewhere) isn't undo.
11. **Opening the editor** says "Finding where each VOD can be cut…" while keyframe lists load (a rebuild reads the whole file).
12. **Order**: `project.matches` stays sorted by place on the time bar. Matches whose VOD isn't on the timeline (can't happen through the UI) are kept, at the end, and not shown.

### Code

core `commonMain`, package `de.fgchamburg.vodhelper.core.marking`:

```kotlin
/** Where a VOD can be cut without re-encoding: its start, each keyframe, its end. Whole ms, ascending, distinct. */
class CutPoints(durationMillis: Long, keyframeMicros: List<Long>) {
    val millis: List<Long>              // 0, keyframes (µs / 1000 rounded down, only those in 0..duration), duration
    fun atOrBefore(offsetMillis: Long): Long   // last ≤ offset (offset clamped to 0..duration)
    fun atOrAfter(offsetMillis: Long): Long    // first ≥ offset (offset clamped)
}

/** A match on the time bar. [index] into Project.matches; [number] = index + 1. */
data class MatchBlock(val index: Int, val vodIndex: Int, val startMillis: Long, val endMillis: Long) { val lengthMillis: Long }

enum class Edge { START, END }

/** The editor's marks. [undo] holds earlier match lists, newest last. [message] explains the last refusal or stop. */
data class MarkState(
    val matches: List<Match>,
    val pendingStart: Long? = null,     // global ms, already snapped
    val undo: List<List<Match>> = emptyList(),
    val message: String? = null,
) { val canUndo: Boolean }

/** Pure marking rules on one timeline. [cuts] has one entry per timeline VOD. */
class Marking(val timeline: Timeline, private val cuts: List<CutPoints>) {
    fun blocks(matches: List<Match>): List<MatchBlock>
    fun markStart(state: MarkState, global: Long): MarkState
    fun markEnd(state: MarkState, global: Long): MarkState
    /** [from] is the state when the drag began; the result has at most one undo step more than [from]. */
    fun moveEdge(from: MarkState, index: Int, edge: Edge, global: Long): MarkState
    fun delete(state: MarkState, index: Int): MarkState
    fun undo(state: MarkState): MarkState
    /** The edge nearest [global] within [toleranceMillis]; on a tie the end of the block left of [global]... */
    fun edgeNear(blocks: List<MatchBlock>, global: Long, toleranceMillis: Long): Pair<Int, Edge>?
}
```

Every successful change clears `message`, pushes the old `matches` onto `undo` (only if the list really changed) and keeps `matches` sorted. A refusal only sets `message`.

`MarkMessages` (commonMain, `marking`): button texts and keys line, `insideMatch(n)`, `overlaps(n)`, `ACROSS_VODS`, `NO_START`, `END_BEFORE_START`, `EDGE_AT_OTHER_EDGE`, `edgeAtMatch(n)`, `EDGE_AT_VOD`, `cutPointsUnreadable(vodIndex)`, `matchTitle(block)`, `startEnd(block)`, `length(block)`, `pendingStart(global)`, `EMPTY_LIST`.

core `jvmMain`: `KeyframeCache.readOrBuild(projectFolder, vodId, video: Path, ffprobe: String?, runner: ProcessRunner): List<Long>?` reads the cache or rebuilds it with `MediaProbe.keyframesCommand` and writes it. `YtDlpVodFetcher` uses the same probe helper.

app:
- `AppRoot`: new parameter `keyframes: (folder: String, vod: TimelineVod) -> List<Long>? = { _, _ -> null }`. `openEditor` loads cut points for every timeline VOD off the UI thread before starting the player; a null list → `editorNotice = MarkMessages.cutPointsUnreadable(i)` and no player. Holds `marking: Marking?`, `marks: MarkState`, `dragFrom: MarkState?`. Each change that alters `matches` updates `project` and `saveChange(open) { it.copy(matches = …) }` (a drag saves on release only).
- `Main`: passes `keyframes` built on `KeyframeCache.readOrBuild` with `downloadTools()?.ffprobe` and `SystemProcessRunner()`.
- `EditorScreen`: list panel (width 320 dp) on the right of the video with the Match start / Match end / Undo buttons, the pending-start hint, the message, and the rows (tag `match-<n>`, Delete button). Keys I, O, Ctrl/Cmd+Z. New parameters: `blocks`, `marks`, `onMarkStart`, `onMarkEnd`, `onUndo`, `onDelete(index)`, `onEdgeDrag(index, edge, global)`, `onEdgeDragEnd()`; `edgeNear` passed through to the time bar.
- `TimeBar`: draws blocks (tertiary colour) with solid edges and the pending start (dashed-looking thin line + small flag). One `awaitEachGesture` handler: press near an edge → edge drag (moves only once the pointer moves; a press without moving seeks); else seek on press and on every move. Resize cursor over an edge.
- `UiSnapshots`: 70 `70-editor-matches.png`, 71 `71-editor-start-set.png`, 72 `72-editor-refused.png`.

## Steps

1. **Cut points** — `CutPoints` + `CutPointsTest`: keyframes [0, 2_000_500, 4_000_999] µs in a 5_000 ms VOD → millis [0, 2000, 4000, 5000]; atOrBefore(3_999)=2000, atOrBefore(4_000)=4000, atOrAfter(2_001)=4000, atOrAfter(4_001)=5000; first keyframe at 1_000_000 µs: atOrBefore(500)=0; keyframes beyond the duration dropped; unsorted / duplicate input handled.
2. **Marking rules** — `MarkState`, `MatchBlock`, `Edge`, `Marking`, `MarkMessages` + `MarkingTest` / `MarkMessagesTest`, on a 2-VOD timeline (10 s with keyframes every 2 s, 6 s with keyframes every 3 s). Cases listed in Acceptance checks.
3. **Keyframe list for the editor** — `KeyframeCache.readOrBuild` + tests with a fake `ProcessRunner` (cache present → no ffprobe call; missing → ffprobe called, list written; ffprobe fails or no keyframes → null; ffprobe path null → null). Fetcher reuses the probe helper; its tests stay green.
4. **Time bar and editor screen** — `TimeBar`, `EditorScreen` changes + `EditorScreenTest` additions (the time bar is tested through the editor screen).
5. **Wiring** — `AppRoot`, `Main`, existing editor tests pass `keyframes`; `AppRootTest.marking a match in the editor saves it`, `a vod without a readable keyframe list says so`.
6. **Snapshots** — 70–72.

## Out of scope

- Match details (game, round, players, characters, start.gg pick): FGC-14.
- Export and how the stored millisecond maps back to the keyframe: FGC-16.
- Matches across a VOD boundary (design: mark as two matches).
- Saving the pending start or the undo stack across editor sessions (Agent notes: undo in memory only).
- Keyframe ticks drawn on the time bar.
