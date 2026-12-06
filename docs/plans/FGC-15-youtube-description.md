# FGC-15: Build the YouTube description with chapters — Plan

**Ticket:** FGC-15 — Build the YouTube description with chapters — https://linear.app/xunfosechunfos/issue/FGC-15/build-the-youtube-description-with-chapters

**Goal:** The app builds the YouTube description from the project: the user's header, then one chapter line per match (its start in the exported video and its name). The header is edited and saved in the project; the description is previewed with a Copy button and warnings when YouTube wouldn't show chapters.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`: "Description format", "Determinism", "Constraints" (YouTube chapter rules), "Project file" (description header), "Parts" (Description builder: pure function project → text).

**Stacked on FGC-14** (`renatorezendecosta/fgc-14-add-details-to-each-match`, PR #20): `MatchName.of(details)`, match details on `Match`, schema 4.

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | The app builds a description: an editable header, then one line per match with its start time in the final video and its name | `DescriptionBuilderTest` (`header, blank line, then one line per match`, `chapter starts are the summed lengths of the matches before`, `a match without details is called Match N`, `a blank header leaves only the chapters`, `matches outside the picked vods are left out`); `DescriptionSectionTest.typing the header calls back`; `AppRootTest.the description header is saved and the preview follows it`; snapshot 90 |
| 2 | The first chapter is always at 0:00; hours appear only for videos an hour or longer | `DescriptionBuilderTest.first chapter is at 0 00`, `timestamps get hours from one hour on` (59:59 / 1:00:00 boundary, 10:00:00 and more), `parts of a second are dropped` |
| 3 | The header is saved in the project | `AppRootTest.the description header is saved and the preview follows it` (stored `descriptionHeader`); field already in `project.json` since schema 1 (`ProjectJsonTest`) |
| 4 | The app warns when YouTube won't show chapters: fewer than 3 matches, or a match under 10 seconds | `DescriptionBuilderTest.fewer than three matches warns`, `a match under ten seconds warns, ten seconds does not`, `no warnings with three long matches`; `DescriptionSectionTest.shows the warnings`; snapshot 91 |
| 5 | The same project always gives exactly the same description | `DescriptionBuilderTest.the same project gives the same text, also after saving and loading` (build twice; encode/decode through `ProjectJson`, then build); `windows line breaks in the header become plain ones`; no clock, locale or unordered collection in the builder |
| 6 | The user can preview and copy the description at any time | `DescriptionSectionTest.shows the whole description`, `copy says so only when the clipboard took the text`; `AppRootTest...` (copy hands over the built text); snapshot 90 |
| — | Agent notes: pure function project → text; times from summed lengths of snapped matches; fixtures incl. hour boundary | `DescriptionBuilder.build(project)` in core, no Compose; checks 1, 2 |

## Approach

### Decisions

1. **No model change.** `Project.descriptionHeader` exists since schema 1, so `PROJECT_SCHEMA_VERSION` stays 4. The header is saved exactly as typed (like the project name, via `saveChange`).
2. **Which matches, in what order:** `project.matches` in list order (the editor keeps it in time bar order), leaving out a match whose start VOD isn't among `project.vods`, whose start and end are in different VODs, or that doesn't end after it starts (only a hand-edited file), the same rule as `Marking.blocks`: the exporter can't cut those. A chapter's number is its place in `project.matches` + 1, the same "Match N" the editor shows.
3. **Times:** a match's length is `end.millis − start.millis` (positions are saved already snapped to keyframes, so these are the exporter's cut points). Chapter k starts at the sum of the lengths of the chapters before it; the first is at 0.
4. **Timestamp format**, per timestamp, whole seconds rounded **down** (a chapter never starts after its match): under one hour `m:ss` (`0:00`, `12:34`, `59:59`), from one hour `h:mm:ss` (`1:00:00`, `10:02:03`). This is the design's own example (`0:00`, `12:34`, `1:02:10` in one description); hours therefore only appear in videos an hour or longer. Rounding down keeps every chapter ≥ 10 s when its match is ≥ 10 s (⌊a+L⌋ − ⌊a⌋ ≥ L for whole-second L). Built with `padStart`, no `String.format` / locale.
5. **Line name:** `MatchName.of(details)`, or `"Match N"` when a match has no details yet (FGC-14's list already flags what's missing).
6. **Text:** `"\r\n"` and `"\r"` in the header become `"\n"` and trailing whitespace is trimmed; the text is the header (when not blank), a blank line, then the chapter lines, each `"<timestamp> <name>"`, joined with `"\n"`, ending with one `"\n"`. Blank header → only the chapter lines. No matches → only the header (or `""`).
7. **Warnings** (plain strings from `DescriptionMessages`, in this order): fewer than 3 chapters → one warning; then one per chapter shorter than 10 000 ms, in chapter order. Wording:
   - `"YouTube shows chapters only when there are at least 3 matches. There are $count so far."` (count 1 → "There is 1 so far.")
   - `"Match $number is only ${seconds} s long. YouTube shows chapters only when each one is at least 10 seconds, so lengthen or remove it."` (seconds rounded down)
8. **Where:** a **YouTube description** section on the project screen, under the start.gg event: multi-line header field (label "Header", placeholder hint), the warnings in the error colour, the full description in a read-only monospace box, and a **Copy description** button that shows "Copied" until the text changes. The project screen is reachable any time a project is open (the editor's "Back to project"). Export (FGC-16+) will reuse `DescriptionBuilder`.
9. **Copying** goes through a `fun interface TextCopier { fun copy(text: String) }` passed into `AppRoot` (default `SystemTextCopier`, AWT system clipboard), like `BrowserOpener`, so tests use a fake and never touch the real clipboard.

### Code

core `commonMain`, new package `de.fgchamburg.vodhelper.core.description`:

```kotlin
/** One chapter line. [number] is the match's place in Project.matches + 1. */
data class Chapter(val number: Int, val startMillis: Long, val lengthMillis: Long, val name: String)

data class Description(val text: String, val chapters: List<Chapter>, val warnings: List<String>)

/** Pure: the same project always gives the same description. */
object DescriptionBuilder {
    const val MIN_CHAPTERS = 3
    const val MIN_CHAPTER_MILLIS = 10_000L
    fun build(project: Project): Description
    /** "0:00", "12:34", "59:59", "1:00:00"; whole seconds rounded down. */
    fun timestamp(millis: Long): String
}

object DescriptionMessages {
    const val SECTION = "YouTube description"
    const val HEADER_LABEL = "Header"
    const val HEADER_HINT = "Text above the chapters, e.g. the event name and a link to the results"
    const val PREVIEW_LABEL = "Preview"
    const val COPY = "Copy description"
    const val COPIED = "Copied"
    const val CHAPTERS_HINT = "One chapter per match, with its start in the exported video. Fill in match details in the editor to name them."
    fun tooFewMatches(count: Int): String
    fun tooShort(number: Int, lengthMillis: Long): String
}
```

app:
- `TextCopier.kt`: `fun interface TextCopier`, `object SystemTextCopier` (AWT `Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)` in `runCatching`).
- `DescriptionSection.kt`: `@Composable fun DescriptionSection(header: String, description: Description, onHeaderChange: (String) -> Unit, onCopy: () -> Unit)`; tags `description-header`, `description-preview`, `description-copy`, `description-warning-<i>`; `copied` remembered with key `description.text`.
- `ProjectScreen`: new slot `descriptionSection: @Composable () -> Unit = {}` after `eventSection()`.
- `AppRoot`: new param `copyText: TextCopier = SystemTextCopier`; passes `DescriptionSection(current.descriptionHeader, DescriptionBuilder.build(current), onHeaderChange = { project = project?.copy(descriptionHeader = it); saveChange(open) { p -> p.copy(descriptionHeader = it) } }, onCopy = { copyText.copy(description.text) })`. `Main.kt` unchanged (default).

## Steps

### Task 1: Description builder (core)

Files: `core/src/commonMain/.../core/description/DescriptionBuilder.kt`, `DescriptionMessages.kt`; `core/src/commonTest/.../core/description/DescriptionBuilderTest.kt`.

Fixture: VODs `"a"` (2 h) and `"b"` (1 h); helper `match(vod, start, end, details?)`.
- `header, blank line, then one line per match`: header `"Hamburg Weekly #13\nResults: start.gg"`, three named matches → exact text.
- `chapter starts are the summed lengths of the matches before`: lengths 754 500, 61 000, 3 000 000 across both VODs with gaps between → starts 0, 754 500, 815 500 → `0:00`, `12:34`, `13:35`.
- `first chapter is at 0 00` even when the first match starts late in its VOD.
- `timestamps get hours from one hour on`: `timestamp(3_599_999) == "59:59"`, `timestamp(3_600_000) == "1:00:00"`, `timestamp(36_123_000) == "10:02:03"`, `0 → "0:00"`, `9_000 → "0:09"`; and a built project whose second chapter starts at exactly 3 600 000 → `1:00:00`, first `0:00`.
- `parts of a second are dropped`: `timestamp(754_999) == "12:34"`.
- `a match without details is called Match N`.
- `a blank header leaves only the chapters`; `no matches gives only the header`.
- `matches outside the picked vods are left out` (unknown VOD, and start/end in different VODs), and numbers keep their list place.
- warnings: `fewer than three matches warns` (2 → count text; 0 matches too), `a match under ten seconds warns, ten seconds does not` (9 999 warns, 10 000 doesn't), `no warnings with three long matches`.
- `the same project gives the same text, also after saving and loading`; `windows line breaks in the header become plain ones`.

- [ ] `make check`. Commit `FGC-15: description builder`.

### Task 2: Description section and wiring (app)

Files: `TextCopier.kt`, `DescriptionSection.kt`, `ProjectScreen.kt`, `AppRoot.kt`; tests `DescriptionSectionTest.kt`, `AppRootTest.kt`.
- `DescriptionSectionTest`: `shows the whole description` (preview node text = built text); `typing the header calls back`; `shows the warnings`; `copy says so only when the clipboard took the text` (callback; "Copied" shown after click).
- `AppRootTest.the description header is saved and the preview follows it`: open a project with three matches; type into `description-header`; stored `descriptionHeader` equals typed text; preview contains it; click Copy → fake `TextCopier` received `DescriptionBuilder.build(stored).text`.

- [ ] `make check`. Commit `FGC-15: description section on the project screen`.

### Task 3: Snapshots

`UiSnapshots`: project with the editor fixture's three VODs and four detailed matches (one over the hour mark), header filled:
- `90-project-description.png`: section with preview, no warnings.
- `91-project-description-warnings.png`: two matches, one 7 s long.

- [ ] `make ui-snapshots TICKET=FGC-15`, look at each. Commit `FGC-15: snapshots 90-91`.

## Out of scope

- Writing `<title>-description.txt` and passing the text to the YouTube upload (export / upload tickets reuse `DescriptionBuilder`).
- Editing the export title.
- A separate preview inside the editor screen.
- Warning about matches without details (FGC-14's "Missing" tag covers it); they appear as "Match N".
