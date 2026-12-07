# FGC-14: Add details to each match — Plan

**Ticket:** FGC-14 — Add details to each match — https://linear.app/xunfosechunfos/issue/FGC-14/add-details-to-each-match

**Goal:** In the editor, each marked match gets its details: game, round, player 1, player 2 and each player's characters. The user picks the start.gg match from a list they can search by player or round, which fills every field; any field can also be typed or corrected by hand, and those hand changes survive a start.gg Refresh. Each match's name is built from its details (`Winners Final – Alice (Ryu) vs Bob (Ken)`). start.gg matches already used by another marked match say so in the list, and marked matches with missing details are highlighted.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`: "Main flow" step 4 (refresh) and step 5 (details, name format), "Project file" (matches: details + start.gg match ID), "Constraints" (characters only when reported; fill or fix by hand), "Determinism".

**Stacked on FGC-13** (`renatorezendecosta/fgc-13-mark-where-each-match-starts-and`, PR #18), which adds `core/.../marking` (`Marking`, `MarkState`, `MatchBlock`, `MarkMessages`) and the match list in `EditorScreen`. FGC-9 added `StartggEventSection`, `StartggApi.event` and `StartggMessages.matchTitle`.

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | For a marked match, the user picks the start.gg match from a list they can search by player or round | `SetSearchTest` (player, round, several words, case, empty query); `MatchDetailsPanelTest.search narrows the start gg list`, `picking a start gg match calls back`, `without an event it says to link one`; `EditorScreenTest.details button opens the match's details`; `AppRootTest.picking a start gg match fills the details and saves them`; snapshot 81 |
| 2 | Picking fills in game, round, player 1, player 2 and each player's characters | `MatchDetailsEditsTest.picking fills every field and keeps the set id`, `picking clears earlier hand changes`; `AppRootTest.picking a start gg match fills the details and saves them` (stored match) |
| 3 | Any field can be typed or corrected by hand; manual changes survive a start.gg refresh | `MatchDetailsEditsTest.typing a field marks it as typed by hand`, `refresh fills only fields not typed by hand`, `refresh leaves matches without a set or with an unknown set alone`, undo cases; `MatchDetailsPanelTest.typing a field calls back`, `character suggestions complete the field`; `AppRootTest.typing a detail saves it`, `refresh reloads the matches and keeps match marks` (now: positions and typed fields kept, untouched fields updated); `ProjectJsonTest` (schema 4 round trip, schema 3 file loads) |
| 4 | Each match's name is built from its details, e.g. "Winners Final – Alice (Ryu) vs Bob (Ken)" | `MatchNameTest` (full, several characters joined with "/", ", " input normalised, blank round, blank player, no characters, nothing at all → null); `EditorScreenTest.a match row shows its name and what is missing`; snapshot 80 |
| 5 | start.gg matches already used are marked in the list so they aren't picked twice by accident | `SetSearchTest.usedBy…`; `MatchDetailsPanelTest.a set used by another match says which`; snapshot 81 |
| 6 | Matches missing details are highlighted in the match list | `MatchDetailsEditsTest.missing…`; `DetailsMessagesTest.missing…`; `EditorScreenTest.a match row shows its name and what is missing`; snapshot 80 |
| — | Agent notes: fields on the match + optional `startggSetId`; which fields were typed by hand; name is a pure function; "/" between characters; character autocomplete from the event's character list | `Match.edited` (schema 4); `MatchName` pure; `CharacterSuggestionsTest`; `StartggEventApiTest` (event keeps its character list); snapshot 82 |

## Approach

### Decisions (posted as a Linear comment)

1. **Model (schema 3 → 4).** `Match` gets `edited: List<MatchField> = emptyList()`: the fields typed by hand, distinct, in `MatchField` order. `StartggEvent` gets `characters: List<String> = emptyList()`: the event game's character names, for autocomplete offline. `MatchField` = `GAME, ROUND, PLAYER1, CHARACTERS1, PLAYER2, CHARACTERS2`, written as `"game"`, `"round"`, `"player1"`, `"characters1"`, `"player2"`, `"characters2"`. Older files load with empty lists; an event loaded before schema 4 has no character list until its next Refresh.
2. **Picking** a start.gg match copies all six fields from it, sets `startggSetId`, and clears `edited` (the user chose to take start.gg's values). Picking is one undo step.
3. **Typing** a field sets it and adds it to `edited`, whether or not the match has a start.gg match. Typed changes to the same field of the same match in a row are one undo step (not one per key); any other change ends the run. Undo restores details too, because undo restores the whole match list.
4. **Refresh** (project screen, FGC-9's button) now also updates the marked matches: for each match whose `startggSetId` is in the reloaded event, every field **not** in `edited` takes the reloaded value. Matches without a set, or whose set isn't in the event any more (or another event was loaded), are left as they are. Match positions never change. The hint under Refresh says so.
5. **Name** = `MatchName.of(details)`: `"<round> – <player 1>[ (<chars>)] vs <player 2>[ (<chars>)]"`; no `"<round> – "` when round is blank; a blank player shows `?`; characters are split on `/` or `,`, trimmed, blanks dropped, joined with `/`. Null when round and both players are blank (no details yet). Game isn't in the name (one game per event). FGC-9's `StartggMessages.matchTitle` uses the same function (blank → `"? vs ?"`), so the start.gg list and the editor show matches the same way; start.gg characters are now stored joined with `/`.
6. **Search** (`SetSearch.filter`): the query is split on whitespace; a set matches when every word is found (case-insensitive, `lowercase()`) in its round, player 1 or player 2 text. Empty query → all sets, start.gg's order kept.
7. **Already used**: a set whose ID is another match's `startggSetId` shows "Used for match N" (first such match). It can still be picked (two halves of one match split by a VOD restart, per the design). The edited match's own set shows "Picked for this match".
8. **Missing details**: a match misses a field when it's blank. All six count (characters too: the user should fill what start.gg didn't report). Its list row gets a tinted tag "Missing: round, player 2's characters".
9. **Character autocomplete**: under each characters field, up to 5 suggestions for the word being typed (text after the last `/` or `,`, trimmed): names starting with it first, then names containing it, case-insensitive, an exact match left out. Clicking one replaces that word and joins all with `/` (`"Ryu, Ke"` + Ken → `"Ryu/Ken"`). Suggestions come from the project's event characters; without an event, none.
10. **Where in the editor**: each match row gets a **Details** button. It opens a details panel in place of the match list (wider: 640 dp): left half the six fields, right half the start.gg search and list; **Done** returns to the list. While it's open the editor's shortcut keys are off (they'd swallow letters typed into the fields); the player buttons and the time bar still work. Edge drags can't reorder matches, so the edited index stays valid; if it's ever out of range the panel closes.
11. **List row**: the name (when there is one) above the existing "Match N · VOD K", span and length lines; the Missing tag under them.
12. **Saving**: every change goes through the existing `setMarks` → `saveChange`, so each keystroke is saved like other edits (SaveQueue keeps order).

### Code

core `commonMain`, `project/Project.kt`:

```kotlin
const val PROJECT_SCHEMA_VERSION = 4

@Serializable enum class MatchField {
    @SerialName("game") GAME, @SerialName("round") ROUND,
    @SerialName("player1") PLAYER1, @SerialName("characters1") CHARACTERS1,
    @SerialName("player2") PLAYER2, @SerialName("characters2") CHARACTERS2,
}
fun MatchDetails.get(field: MatchField): String
fun MatchDetails.with(field: MatchField, value: String): MatchDetails

data class StartggEvent(val url: String, val name: String, val sets: List<StartggSet> = emptyList(), /** Added in schema 4. */ val characters: List<String> = emptyList())
data class Match(val start: VodPosition, val end: VodPosition, val details: MatchDetails = MatchDetails(), val startggSetId: String? = null, /** Added in schema 4. */ val edited: List<MatchField> = emptyList())
```

core `commonMain`, `marking/Marking.kt`: `MarkState` gets `val lastEdit: Pair<Int, MatchField>? = null` (the match index and field of the last typed change, for merging undo steps). `Marking.changed` and `Marking.undo` set it to null.

core `commonMain`, new package `de.fgchamburg.vodhelper.core.details`:

```kotlin
object MatchName {
    fun of(details: MatchDetails): String?
    /** "Ryu, Ken" / "Ryu/Ken" / " Ryu / " → "Ryu/Ken" / "Ryu/Ken" / "Ryu". */
    fun characters(text: String): String
}

object MatchDetailsEdits {
    fun typed(match: Match, field: MatchField, value: String): Match          // sets value, adds field to edited (sorted by ordinal)
    fun picked(match: Match, set: StartggSet): Match                        // all fields from set, startggSetId = set.id, edited = []
    fun refreshed(matches: List<Match>, event: StartggEvent): List<Match>   // decision 4
    fun missing(details: MatchDetails): List<MatchField>                    // blank fields, MatchField order
}

/** On MarkState, for the editor; [index] into matches; out-of-range index → state unchanged. */
fun MarkState.typed(index: Int, field: MatchField, value: String): MarkState   // undo step unless lastEdit == index to field; sets lastEdit; message = null; same value → unchanged
fun MarkState.picked(index: Int, set: StartggSet): MarkState                   // one undo step, lastEdit = null; unchanged match → state unchanged

object SetSearch {
    fun filter(sets: List<StartggSet>, query: String): List<StartggSet>
    /** Number (index + 1) of the first match other than [exceptIndex] that uses [setId], or null. */
    fun usedBy(matches: List<Match>, setId: String, exceptIndex: Int): Int?
}

object CharacterSuggestions {
    fun suggest(text: String, characters: List<String>, limit: Int = 5): List<String>
    fun complete(text: String, choice: String): String
}

object DetailsMessages {
    const val DETAILS = "Details"
    const val DONE = "Done"
    const val FIELDS_HEADING = "Match details"
    const val PICK_HEADING = "Pick the match from start.gg"
    const val SEARCH_LABEL = "Search by player or round"
    const val NO_EVENT = "Link a start.gg event in the project to pick matches from it. You can still type the details here."
    const val NO_RESULTS = "No start.gg match fits this search."
    const val PICKED_HERE = "Picked for this match"
    const val TYPED_HINT = "Typed by hand: kept when start.gg is refreshed"
    fun heading(number: Int) = "Match $number"
    fun label(field: MatchField): String      // "Game", "Round", "Player 1", "Player 1's characters", "Player 2", "Player 2's characters"
    fun usedFor(number: Int) = "Used for match $number"
    /** "Missing: round, player 2's characters"; null when nothing is missing. Names are label(field) lowercased-first-letter: "game", "round", "player 1", "player 1's characters", … */
    fun missing(fields: List<MatchField>): String?
}
```

`StartggApi.event`: `StartggEvent(..., characters = names)` where names = the videogame's character names, distinct, sorted with `String.CASE_INSENSITIVE_ORDER` then natural order. `StartggEventMapping.picks` joins with `"/"`. `StartggMessages.matchTitle(details) = MatchName.of(details) ?: "? vs ?"`. `StartggMessages.REFRESH_HINT = "Refresh loads the matches again when organizers fix results. Your match marks, and details you typed by hand, stay as they are."`

app:
- `MatchDetailsPanel.kt` (new, stateless): `@Composable fun MatchDetailsPanel(number: Int, index: Int, match: Match, matches: List<Match>, event: StartggEvent?, query: String, onQueryChange: (String) -> Unit, onPick: (StartggSet) -> Unit, onType: (MatchField, String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier)`. Header row: `heading(number)` (titleSmall), Spacer, `TextButton(DONE)` (tag `details-done`). Below, a Row of two columns (weight 1 each, 16 dp apart):
  - Left (verticalScroll): `FIELDS_HEADING`; one single-line `OutlinedTextField` per `MatchField` in order (label `label(field)`, tag `field-<serial name>`, e.g. `field-characters1`), with `supportingText = TYPED_HINT` when the field is in `match.edited` and `match.startggSetId != null`. Under each characters field, `CharacterSuggestions.suggest(value, event?.characters.orEmpty())` as `TextButton`s in a Row/FlowRow (tag `suggestion-<field serial>-<name>`), click → `onType(field, complete(value, name))`.
  - Right: `PICK_HEADING`; without an event `NO_EVENT`; else `OutlinedTextField` (tag `set-search`, label `SEARCH_LABEL`) and a `LazyColumn` of `SetSearch.filter(event.sets, query)` (`NO_RESULTS` when empty): each row a clickable `Surface` (tag `pick-<set id>`, `secondaryContainer` when it's `match.startggSetId`, else `surfaceVariant`) with `StartggMessages.matchTitle(set.details)` and, if `set.id == match.startggSetId` → `PICKED_HERE`, else if `usedBy(matches, set.id, index)` → `usedFor(n)` (labelSmall, tag `used-<set id>`).
- `EditorScreen`: new parameters `matches: List<Match> = emptyList()` (Project.matches; `MatchBlock.index` indexes it), `onDetails: (index: Int) -> Unit = {}`, `detailsPanel: (@Composable (Modifier) -> Unit)? = null`. When `detailsPanel != null` it's shown with `Modifier.width(DETAILS_WIDTH = 640.dp).fillMaxHeight()` instead of `MatchPanel`, and the key handler returns false for every key. In `MatchPanel` rows: the name line (`MatchName.of(details)`, bodyMedium, tag `match-name-<n>`) above the title when not null; after length, `DetailsMessages.missing(MatchDetailsEdits.missing(details))` in a `Surface(errorContainer)` (labelSmall, tag `missing-details-<n>`); a `TextButton(DETAILS)` (tag `details-<n>`) before Delete.
- `AppRoot`: state `detailsIndex: Int?`, `setQuery: String` (reset in `closeEditor` and when opening a panel). EditorScreen gets `matches = marks.matches`, `onDetails = { detailsIndex = it; setQuery = "" }`, and `detailsPanel` when `detailsIndex` is in `marks.matches.indices` (else null): `MatchDetailsPanel(i + 1, i, marks.matches[i], marks.matches, current.startggEvent, setQuery, { setQuery = it }, { setMarks(open, marks.picked(i, it)) }, { f, v -> setMarks(open, marks.typed(i, f, v)) }, { detailsIndex = null }, it)`. On a loaded event: `val refreshed = MatchDetailsEdits.refreshed(<matches>, event)`; `project = project?.copy(startggEvent = event, matches = refreshed(project.matches))`, `saveChange(open) { it.copy(startggEvent = event, matches = MatchDetailsEdits.refreshed(it.matches, event)) }`; if the editor is open meanwhile (`marking != null`), `marks = marks.copy(matches = MatchDetailsEdits.refreshed(marks.matches, event))`.

## Steps

### Task 1: Model and pure details logic (core)

Files: `core/.../project/Project.kt`, `core/.../marking/Marking.kt`, new `core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/details/{MatchName,MatchDetailsEdits,SetSearch,CharacterSuggestions,DetailsMessages}.kt`; tests in `core/src/commonTest/.../details/` and `project/ProjectJsonTest.kt`, `jvmTest/.../project/FileProjectStoreTest.kt` (the "too new" file becomes schema 5).

Tests (values to use):
- `MatchNameTest`: `MatchDetails("SF6", "Winners Final", "Alice", "Bob", "Ryu", "Ken")` → `"Winners Final – Alice (Ryu) vs Bob (Ken)"`; characters1 `"Ryu, Ken"` → `"… Alice (Ryu/Ken) vs …"`; `" Ryu / Ken /"` → `"Ryu/Ken"`; round blank → `"Alice (Ryu) vs Bob (Ken)"`; player2 and characters2 blank → `"Winners Final – Alice (Ryu) vs ?"`; no characters → `"Winners Final – Alice vs Bob"`; all of round/player1/player2 blank (game and characters set) → null.
- `MatchDetailsEditsTest`: `typed` on characters1 sets value and `edited == [CHARACTERS1]`; typing PLAYER2 then GAME → `edited == [GAME, PLAYER2]` (ordinal order, no duplicates). `picked` from `StartggSet("101", full)` onto a match with other details and `edited = [ROUND]` → details == full, `startggSetId == "101"`, `edited` empty, positions unchanged. `refreshed`: match with set "101", `edited = [CHARACTERS1]`, characters1 `"Ryu/Ken"` typed; event set 101 now has round `"Grand Final"`, characters1 `"Ryu"` → round updated, characters1 stays `"Ryu/Ken"`, edited unchanged; a match without a set and a match with set `"999"` (not in event) are returned equal; order and positions unchanged. `missing(MatchDetails(game = "SF6", player1 = "Alice"))` → `[ROUND, CHARACTERS1, PLAYER2, CHARACTERS2]`; full → empty.
- MarkState (in `MatchDetailsEditsTest`, using a `Marking` like `MarkingTest`'s to add matches): `typed(0, PLAYER1, "A")`, then `"Al"`, then `"Ali"` → one undo step more than before; then `typed(0, PLAYER2, "B")` → another step; `Marking.undo` → player2 blank again, player1 `"Ali"`; after `marking.markStart/markEnd` (a change) a typed change on the same field is a new step; `typed` with the current value → state unchanged (same undo); out-of-range index → unchanged; `picked` adds exactly one step and `lastEdit == null`.
- `SetSearchTest`: sets Winners Final Alice/Bob, Losers Final Carol/Dave, Winners Round 1 Alice/Erin: `"alice"` → 1st and 3rd; `"WINNERS alice"` → 1st and 3rd; `"winners final"` → 1st; `"losers bob"` → none; `"  "` → all, same order; `usedBy` with matches [set 101, none, set 101] → `usedBy(matches, "101", 0) == 3`, `usedBy(matches, "101", 2) == 1`, unused id → null, `usedBy([set 101], "101", 0) == null`.
- `CharacterSuggestionsTest`: characters `["Akuma", "Chun-Li", "Ken", "Kimberly", "Ryu"]` (within each group the list's order is kept): `suggest("K")` → `["Ken", "Kimberly", "Akuma"]` (starts with first, then contains); `suggest("Ryu/u")` → `["Akuma", "Chun-Li", "Ryu"]`; `suggest("Ryu, li")` → `["Chun-Li"]`; `suggest("")` and `suggest("Ryu/")` → empty; `suggest("ken")` → empty (exact match left out); `suggest("K", limit = 1)` → `["Ken"]`. `complete("Ryu, Ke", "Ken") == "Ryu/Ken"`, `complete("k", "Ken") == "Ken"`, `complete("", "Ken") == "Ken"`.
- `DetailsMessagesTest`: `missing([ROUND, CHARACTERS2]) == "Missing: round, player 2's characters"`; `missing([]) == null`; every `label`.
- `ProjectJsonTest`: golden → `"schemaVersion": 4`, the sample event gets `characters = ["Ken", "Ryu"]` (written after `"sets"`), the sample match gets `edited = [MatchField.CHARACTERS2]` written as `"edited": ["characters2"]` after `"startggSetId"`; edit the golden by hand. New `a schema 3 file loads with no typed fields and no character list` (event + match without the new keys → empty lists, schemaVersion 4). "Too new" literals → 5.

- [ ] Tests first, then implement. `make check`. Commit `FGC-14: match details model, name, search, suggestions and refresh rules`.

### Task 2: start.gg keeps the character list; names everywhere (core)

- `StartggApi.event` passes `characters` (decision 1 / Code). `StartggEventMapping.picks` joins with `"/"`. `StartggMessages.matchTitle` delegates to `MatchName` (decision 5); `REFRESH_HINT` new text.
- Tests: `StartggEventApiTest.loads every page…` expects `characters1 = "Ryu/Chun-Li"` and `characters = listOf("Chun-Li", "Ken", "Ryu")`; other expected `StartggEvent`s in `StartggEventApiTest` / `StartggAccountTest` updated the same way. `StartggMessagesTest.matchTitle` cases: `"Ryu, Ken"` input now gives `"Ryu/Ken"`; add all blank → `"? vs ?"`.
- App tests that compare a loaded event (`AppRootTest.loadedEvent`) get `characters = listOf("Ken", "Ryu")`; `StartggEventSectionTest` / `UiSnapshots` texts with `", "` between characters updated.

- [ ] `make check`. Commit `FGC-14: keep the event's characters; one match name format`.

### Task 3: Details panel and match rows (app)

Files: new `app/.../MatchDetailsPanel.kt`, `EditorScreen.kt` (as in Code). Tests: new `MatchDetailsPanelTest`, `EditorScreenTest` additions:
- `MatchDetailsPanelTest` (event: sets 101 Winners Final Alice (Ryu) vs Bob (Ken), 102 Losers Final Carol vs Dave, 103 Winners Round 1 Alice vs Erin; characters `["Chun-Li", "Ken", "Kimberly", "Ryu"]`; matches: [match 0 with set 101, match 1 with nothing, match 2 with set 103]; editing index 1):
  - `search narrows the start gg list`: query `"alice"` shows `pick-101` and `pick-103`, not `pick-102`; query `"nobody"` shows `NO_RESULTS`.
  - `a set used by another match says which`: `used-101` text `"Used for match 1"`, `used-103` `"Used for match 3"`, no `used-102`; editing index 0 → `used-101` text `PICKED_HERE`.
  - `picking a start gg match calls back` (click `pick-102` → set 102); `typing a field calls back` (`performTextInput` into `field-round` → `ROUND` with the new text); `character suggestions complete the field` (match characters1 `"Ryu/K"` → `suggestion-characters1-Ken` and `…-Kimberly` shown; click Ken → `CHARACTERS1, "Ryu/Ken"`); `typed fields say they're kept on refresh` (match with a set and `edited = [ROUND]` → `TYPED_HINT` shown once); `without an event it says to link one` (`NO_EVENT`, no `set-search`); `done calls back`.
- `EditorScreenTest`: `a match row shows its name and what is missing` (block 0 with full details → `match-name-1` = the name, no `missing-details-1`; block 1 with only player1 `"Alice"` → `match-name-2` = `"Alice vs ?"`, `missing-details-2` = `"Missing: game, round, player 1's characters, player 2, player 2's characters"`); `details button opens the match's details` (click `details-2` → `"details 1"` callback); `while details are open the panel replaces the list and keys are off` (`detailsPanel` given → `match-panel` gone, its content shown, pressing I / Space calls nothing).

- [ ] `make check`. Commit `FGC-14: details panel and names in the match list`.

### Task 4: Wiring and refresh (app)

Files: `AppRoot.kt` (as in Code), `AppRootTest`:
- `picking a start gg match fills the details and saves them`: `openForEditor(project = editorProject.copy(startggEvent = loadedEvent, matches = [one match]))`; open editor; click `details-1`; type `"carol"` into `set-search`; `pick-101` gone; click `pick-102`; stored match has `loadedEvent.sets[1].details`, `startggSetId == "102"`; click `details-done`; `match-name-1` shows `"Losers Final – Carol vs Dave"` and `missing-details-1` shows the characters missing.
- `typing a detail saves it`: same setup; `details-1`; type `"Ryu"` into `field-characters1`; stored match `details.characters1 == "Ryu"`, `edited == [CHARACTERS1]`; Undo after Done → stored characters1 blank again (one undo step for the whole typing).
- `refresh reloads the matches and keeps match marks` (update): match 2 also has `edited = [MatchField.PLAYER2]` with `player2 = "Dave (typed)"`; after Refresh the stored matches have the same positions, match 1 unchanged, match 2's untouched fields from the fixed set (`characters1 = "Ken"`, `characters2 = "Ryu"`, game, players1) and `player2` still `"Dave (typed)"`.

- [ ] `make check`. Commit `FGC-14: pick and type match details in the editor; refresh fills untouched fields`.

### Task 5: Snapshots

`UiSnapshots.renderEditorScreens`: event with ~6 sets (characters `Ryu, Ken, Chun-Li, Juri, Akuma, Kimberly, Luke, Jamie`) on the four matches of snapshot 70:
- `80-editor-match-details.png`: match list, matches 1–2 picked (names), match 3 picked from a set without characters (Missing tag), match 4 with nothing.
- `81-editor-pick-match.png`: details panel for match 3, query `"winners"`, one row "Used for match 1".
- `82-editor-character-suggestions.png`: details panel for match 4 with player 1 typed and characters1 `"Ju"` showing suggestions.

- [ ] `make ui-snapshots TICKET=FGC-14`, look at each. Commit `FGC-14: snapshots 80-82`.

## Out of scope

- Using the names in the YouTube description (description builder ticket) and per-match videos / thumbnails (later).
- Suggesting the start.gg match from the mark's time (design: later version).
- A "clear pick" button or redo; picking another match or typing replaces it.
- Character lists for events loaded before this version until their next Refresh.
- Separate keyboard shortcuts while the details panel is open.
