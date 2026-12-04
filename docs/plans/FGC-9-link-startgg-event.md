# FGC-9: Link a start.gg event and load its matches — Plan

**Ticket:** FGC-9 — Link a start.gg event and load its matches — https://linear.app/xunfosechunfos/issue/FGC-9/link-a-startgg-event-and-load-its-matches

**Goal:** In an open project, the user pastes the link of the start.gg event they streamed and clicks **Load matches**. The app loads every match (set) of the event with game, round, both players and their characters, shows them as a list, and saves them in `project.json`. **Refresh** loads them again later without touching match marks. Matches without reported characters say so.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md` ("Main flow" step 4, "Project file", "Parts → start.gg"). Builds on FGC-4 (projects: `Project.startggEvent`, `ProjectSession`, `SaveQueue`) and FGC-6 (start.gg: `StartggApi`, `StartggAccount`, token in `StoredAccount`).

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | The user pastes a start.gg event link into the project | `StartggEventLinkTest` (link forms accepted / refused); `StartggAccountTest.load event refuses a link that isn't an event`; `StartggEventSectionTest.load is disabled until a link is pasted`; `AppRootTest.pasting an event link loads and saves its matches`; snapshots `30-project-link-event.png`, `32-project-event-not-a-link.png` |
| 2 | The app loads every match in that event: game, round, both players, characters when reported | `StartggEventApiTest.loads every page of sets with game round players and characters`, `requests use the slug the token and pages of 10`, `a set seen on two pages is kept once`, `unknown character ids are left out`, rate-limit / error cases; snapshot `31-project-event-loaded.png` |
| 3 | The loaded matches are saved in the project, so it still works offline | `AppRootTest.pasting an event link loads and saves its matches` (stored `project.json` content); `AppRootTest.a failed refresh keeps the loaded matches`; `ProjectJsonTest` round trip already covers `startggEvent` |
| 4 | A "Refresh" button reloads them when organizers fix results, without touching match marks | `StartggEventSectionTest.shows refresh for the linked event`; `AppRootTest.refresh reloads the matches and keeps match marks` |
| 5 | Matches without reported characters are clearly marked | `StartggMessagesTest` (`missingCharacters` cases); `StartggEventSectionTest.marks matches without characters`; snapshot `31-project-event-loaded.png` |
| — | A real event against start.gg | Manual (Renato): see Manual checks. No real token is available to the agent. |

## Approach

- **No project model change, no schema bump.** FGC-4 already has `Project.startggEvent: StartggEvent(url, name, sets: List<StartggSet(id, details: MatchDetails)>)`. `StartggSet.id` is the start.gg set ID (the agent note "keep the set ID"). Whether characters are missing is read from blank `characters1` / `characters2`, so no flag is stored. `PROJECT_SCHEMA_VERSION` stays as it is; FGC-8 (PR #12) bumps it for its own field.
- **Link → slug** (`StartggEventLink`): trim; drop `http://` / `https://`, then `www.`; the host must be `start.gg` or `smash.gg` (old links), or there is no host at all (`tournament/…/event/…` pasted bare). Cut `?…` and `#…`. Path segments must start `tournament/<t>/event/<e>` (non-empty `t`, `e`); later segments (`/overview`, `/brackets/…`) are ignored. The slug is lowercased. Saved URL is `https://www.start.gg/<slug>`.
- **Schema check** (start.gg schema reference, 2026-12-04): `Query.event(id: ID, slug: String): Event`; `Event { id name tournament { name } videogame sets(page: Int, perPage: Int, sortType: SetSortType, filters: SetFilters): SetConnection }`; `Videogame { name displayName characters: [Character { id name }] }`; `SetConnection { pageInfo { totalPages } nodes: [Set] }`; `Set { id fullRoundText slots(includeByes): [SetSlot { entrant: Entrant { id name } }] games: [Game { orderNum selections: [GameSelection { entrant { id } selectionValue: Int }] }] }`; `SetFilters.hideEmpty`; `SetSortType.ROUND` = "sorted by round and identifier". The agent notes' field names match the schema.
- **Two queries**, both by slug, body `{"query": …, "variables": {…}}`:
  - `EVENT_QUERY = "query Event(\$slug: String) { event(slug: \$slug) { id name tournament { name } videogame { name displayName characters { id name } } } }"`
  - `SETS_QUERY = "query EventSets(\$slug: String, \$page: Int, \$perPage: Int) { event(slug: \$slug) { sets(page: \$page, perPage: \$perPage, sortType: ROUND, filters: { hideEmpty: true }) { pageInfo { totalPages } nodes { id fullRoundText slots { entrant { id name } } games { orderNum selections { entrant { id } selectionValue } } } } } }"`
  - Characters come from `selectionValue` mapped through `videogame.characters` (agent note), not `selection.character`, to keep each set cheap for the 1000-objects-per-request limit. `SETS_PER_PAGE = 10`: about 30 objects per best-of-5 set, and others report 10 sets with games as safe live.
- **Paging:** pages 1, 2, … until `page >= totalPages` (null or 0 counts as 1) or a page has no nodes. Sets keep start.gg's order (by round); a set ID already seen (results changing while paging) is skipped, first one kept.
- **Mapping a set:** `id` = the JSON id's content (preview sets have string IDs). `round` = `fullRoundText ?: ""`. Player 1/2 = `slots[0]` / `slots[1]` `entrant.name ?: ""`. Characters for a player = names of selections whose `entrant.id` equals that slot's entrant id, games sorted by `orderNum` (nulls last, otherwise as given), unknown ids skipped, duplicates removed, joined with `", "`. `game` = `videogame.displayName` if not blank, else `videogame.name ?: ""`. Event `name` = tournament name and event name, blank ones left out, joined with `" – "`.
- **Results:** `EventResult = Loaded(StartggEvent) | NotFound | Rejected | Offline | Failed(reason)`. `data.event == null` → `NotFound`; an answer without `data` → `Failed(message or "unexpected answer")` (added in self-review). GraphQL `errors` → `Failed(errors[0].message)`. HTTP errors map exactly like `currentUser` (400/403 "authentication" or 401 → `Rejected`, else `Failed(message or "HTTP <status>")`). `NetworkException` → `Offline`. The `currentUser` check is unchanged.
- **Rate limit (event loading only):** an answer with status 429, or whose `message` contains "rate limit" (any case), waits `RATE_LIMIT_WAIT_MILLIS = 60_000` (coroutine `delay`) and sends the same request again, at most 3 times; then `Failed(message)`. start.gg allows 80 requests per minute, so a big event (more than 800 sets) can hit it.
- **Account:** `StartggAccount.loadEvent(link): EventLoad` (`Loaded(event) | Failed(message)` with ready-to-show text): bad link → `NOT_AN_EVENT_LINK` without asking start.gg; no stored token → `NOT_CONNECTED`; token flagged → `TOKEN_LOST`; `Rejected` → `markNeedsReconnect()` (same lock and "credential unchanged" rule as `checkStatus`) and `TOKEN_LOST`; `NotFound` / `Offline` / `Failed` → their messages. After `TOKEN_LOST` the app re-reads the account statuses, so Home and Settings offer Reconnect straight away (added in self-review).
- **Saving:** a loaded event replaces `project.startggEvent` only (`copy(startggEvent = …)`); `matches` (the match marks) are never touched, so Refresh can't move or rename marks. A failed load or refresh changes nothing and shows why; the loaded matches stay.
- **Refresh vs load:** one link field and one button. The button says **Refresh** when the field's link is the linked event (same normalized URL) and **Load matches** otherwise, so pasting another event's link and loading it replaces the linked event.
- **UI:** a stateless `StartggEventSection` under the project's name/folder/save status, given to `ProjectScreen` as a slot (`eventSection: @Composable () -> Unit = {}`), so FGC-8's changes to the same screen merge easily. `AppRoot` holds the link text, loading flag and error. It runs `loadEvent` on `Dispatchers.IO` and applies the result only if the same project is still open. It saves through `SaveQueue` with a `saveChange` helper, written the same way as FGC-8's helper.
- **Marking:** each match row shows `Round – Player 1 (Characters) vs Player 2 (Characters)` (the design's match-name format; blank parts left out, a blank player shows `?`). Under it, in a tinted tag: "No characters reported" (neither player has any) or "No character reported for <player>" (one side missing).
- **Snapshots** are numbered 30–32 to stay clear of FGC-6's and FGC-8's 16–20.

## Steps

### Task 1: Load an event from start.gg (core)

Files (`core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/startgg/`):
- `StartggEventLink.kt`: `object StartggEventLink { fun slug(link: String): String?; fun url(slug: String): String }`.
- `StartggJson.kt`: add `variables: JsonObject? = null` to `GraphQlRequest` (not written when null, so the `currentUser` body stays the same); internal DTOs for the two answers (all fields nullable or defaulted; ids as `JsonPrimitive`). Don't reuse the name `StartggEvent` (that is the project model).
- `StartggApi.kt`: `sealed interface EventResult`; `suspend fun event(token: String, slug: String): EventResult`; constants `EVENT_QUERY`, `SETS_QUERY`, `SETS_PER_PAGE = 10`, `RATE_LIMIT_WAIT_MILLIS = 60_000L`, `RATE_LIMIT_RETRIES = 3`. Same token check as `currentUser` (non-printable-ASCII → `Rejected` without a request). Share the POST/header code with `currentUser`; keep `currentUser`'s behavior and tests as they are (no rate-limit retry there).
- `StartggAccount.kt`: `sealed interface EventLoad { data class Loaded(val event: StartggEvent); data class Failed(val message: String) }` and `suspend fun loadEvent(link: String): EventLoad` as in Approach.
- `StartggMessages.kt`: add
  - `EVENT_SECTION = "start.gg event"`
  - `EVENT_INTRO = "Paste the link to the start.gg event you streamed. The app loads its matches with round, players and characters, and keeps a copy in the project."`
  - `EVENT_LINK_LABEL = "start.gg event link"`
  - `EVENT_LINK_EXAMPLE = "https://www.start.gg/tournament/…/event/…"`
  - `LOAD_MATCHES = "Load matches"`, `REFRESH = "Refresh"`
  - `REFRESH_HINT = "Refresh loads the matches again when organizers fix results. Your match marks stay as they are."`
  - `LOADING_MATCHES = "Loading matches from start.gg…"`
  - `NOT_AN_EVENT_LINK = "This isn't a start.gg event link. Open the event on start.gg and copy the link from the address bar. It looks like https://www.start.gg/tournament/…/event/…"`
  - `NOT_CONNECTED = "Connect start.gg in Settings first, then load the matches."`
  - `TOKEN_LOST = "start.gg doesn't accept your token any more. Reconnect start.gg in Settings, then try again."`
  - `EVENT_NOT_FOUND = "start.gg has no event at this link. Check the link and try again."`
  - `LOAD_OFFLINE = "Couldn't reach start.gg. Check your internet connection and try again. Matches loaded before are kept."`
  - `NO_MATCHES = "start.gg has no matches for this event yet."`
  - `fun loadFailed(reason: String) = "Couldn't load the matches from start.gg: $reason"`
  - `fun matchCount(count: Int, game: String)`: `"1 match"` / `"$count matches"`, plus `" · $game"` when `game` isn't blank.
  - `fun matchTitle(details: MatchDetails)`: `"Winners Final – Alice (Ryu, Ken) vs Bob (Ken)"`; no `"<round> – "` when round is blank; no parentheses when that player's characters are blank; a blank player shows `"?"`.
  - `fun missingCharacters(details: MatchDetails): String?`: both blank → `"No characters reported"`; only player 1's → `"No character reported for <player1>"`; only player 2's → same with player 2; both present → null. A blank player name shows `"?"` here too.

Tests (`core/src/commonTest/.../startgg/`):
- `StartggEventLinkTest`: `https://www.start.gg/tournament/fgc-hamburg-weekly-13/event/street-fighter-6/overview` → `tournament/fgc-hamburg-weekly-13/event/street-fighter-6`; `start.gg/tournament/t/event/e`; `  https://start.gg/tournament/t/event/e?tab=1#x  `; `https://smash.gg/tournament/t/event/e`; `tournament/t/event/e`; `https://www.start.gg/tournament/t/event/e/brackets/1/2`; `https://www.start.gg/Tournament/T/Event/E` → lowercased; refused (null): `""`, `https://www.start.gg/tournament/t/details`, `https://example.com/tournament/t/event/e`, `https://www.start.gg/tournament//event/e`, `https://notstart.gg/tournament/t/event/e`. `url("tournament/t/event/e") == "https://www.start.gg/tournament/t/event/e"`.
- `StartggEventApiTest` (new file, `FakeHttpClient`, `runTest`): event answer = tournament "FGC Hamburg Weekly #13", event "Street Fighter 6", videogame displayName "Street Fighter 6", characters 1 Ryu / 2 Ken / 3 Chun-Li.
  - `loads every page of sets with game round players and characters`: page 1 (`totalPages` 2): set `101`, "Winners Final", Alice (entrant 11) vs Bob (12), games listed as orderNum 2 (Alice→3, Bob→2) then orderNum 1 (Alice→1, Bob→2) → `characters1 = "Ryu, Chun-Li"`, `characters2 = "Ken"`. Page 2: set `"preview_9_1_0"`, "Losers Round 1", Carol vs Dave, `games: null` → characters blank. Assert the whole `StartggEvent` (url `https://www.start.gg/tournament/fgc-hamburg-weekly-13/event/street-fighter-6`, name `FGC Hamburg Weekly #13 – Street Fighter 6`, both sets in order).
  - `requests use the slug the token and pages of 10`: 3 requests; `Authorization: Bearer tok`; the event query's variables are `{"slug": …}`; set queries have `page` 1 then 2 and `perPage` 10; the sets query contains `sortType: ROUND` and `hideEmpty: true`.
  - `a set seen on two pages is kept once`.
  - `unknown character ids are left out`.
  - `zero total pages stops after the first page`.
  - `display name falls back to the game name`.
  - `missing event is not found`.
  - `rejected token is rejected` (400 "Invalid authentication token"); `bad token characters are rejected without a request`.
  - `unreachable is offline`.
  - `graphql errors fail with the first message`.
  - `a rate limit waits a minute and tries again`: the first sets request gets 429 `{"success":false,"message":"Rate limit exceeded - api-token"}`, then success → `Loaded`, `currentTime >= 60_000`.
  - `gives up after three rate limit waits` → `Failed` whose reason contains "Rate limit"; 4 sets requests sent.
- `StartggAccountTest` (extend): `load event uses the stored token`, `load event refuses a link that isn't an event` (no request), `load event without a token asks to connect` (no request), `a refused token while loading asks to reconnect` (status `NeedsReconnect`, message `TOKEN_LOST`), `offline while loading keeps the account connected`, `an event start gg doesn't know is not found`.
- `StartggMessagesTest` (new): `matchTitle` full / no characters / blank round / blank player; `missingCharacters` both / one / none; `matchCount` 1 and 42 with and without a game.

- [ ] Tests first, then implement. `make check`. Commit `FGC-9: load a start.gg event's matches in core`.

### Task 2: Event section in the project (app)

Files (`app/src/jvmMain/kotlin/de/fgchamburg/vodhelper/app/`):
- `StartggEventSection.kt` (new, stateless): `@Composable fun StartggEventSection(event: StartggEvent?, link: String, onLinkChange: (String) -> Unit, loading: Boolean, error: String?, onLoad: () -> Unit)`. Title `EVENT_SECTION` (`titleMedium`); `EVENT_INTRO` when no event; `OutlinedTextField` (single line, label `EVENT_LINK_LABEL`, placeholder `EVENT_LINK_EXAMPLE`, tag `startgg-event-link`); a `Button` (tag `startgg-load`) saying `REFRESH` when `StartggEventLink.slug(link)?.let(StartggEventLink::url) == event?.url`, else `LOAD_MATCHES`, enabled when the link isn't blank and not loading; while loading a small `CircularProgressIndicator` and `LOADING_MATCHES`; `error` in the error color. With an event: its name (`titleSmall`), `matchCount(sets.size, sets.firstOrNull()?.details?.game ?: "")`, `REFRESH_HINT` (`bodySmall`), `NO_MATCHES` when empty, then one row per set (tag `startgg-set-<id>`): `matchTitle` and, when `missingCharacters` isn't null, that text in a small `Surface` tinted `tertiaryContainer` (tag `missing-characters-<id>`).
- `ProjectScreen.kt`: new last parameter `eventSection: @Composable () -> Unit = {}`, shown after the existing placeholder text inside the same column.
- `AppRoot.kt`: state `eventLink`, `eventLoading`, `eventError` (reset in `startSession`, `eventLink` = the opened project's `startggEvent?.url ?: ""`); `startgg = accounts.filterIsInstance<StartggAccount>().firstOrNull()`; a `saveChange(open, change)` helper (queue `open.update(change)` in `saves`, then set `saveState` when it lands and the same session is open), also used by rename; `onLoad` runs `loadEvent` on `Dispatchers.IO` (no account → `Failed(NOT_CONNECTED)`), ignores the answer when another session is open, on `Loaded` sets `project = project.copy(startggEvent = event)`, `eventLink = event.url`, and `saveChange(open) { it.copy(startggEvent = event) }`; on `Failed` shows the message. One load at a time.

Tests:
- `StartggEventSectionTest` (new): `load is disabled until a link is pasted`; `shows refresh for the linked event` and `shows load matches for another link`; `marks matches without characters` (a set with both characters has no tag; one with none shows "No characters reported"; one with one side shows "No character reported for Bob"); `shows loading` (button disabled, `LOADING_MATCHES` shown); `shows the error`; `load calls back`.
- `AppRootTest` (extend the fake start.gg answer: a body containing `currentUser` gets the current answer; `query Event(` gets an event; `query EventSets` gets one page with two sets; a switch makes it answer differently after "organizers fixed results", or throw `NetworkException`):
  - `pasting an event link loads and saves its matches`: create project, paste the link, click **Load matches**, wait for the rows; the stored project has the event with both sets; button now says **Refresh**.
  - `refresh reloads the matches and keeps match marks`: a stored project with a linked event and two `Match`es opened from Recent projects; switch the fake; click **Refresh**; the stored sets show the fixed result and `matches` are equal to before.
  - `a failed refresh keeps the loaded matches`: fake offline → `LOAD_OFFLINE` shown; stored event unchanged.
- `UiSnapshots`: `30-project-link-event.png` (no event yet, a link typed), `31-project-event-loaded.png` (event with about 6 sets: all characters, none, one side missing), `32-project-event-not-a-link.png` (error `NOT_AN_EVENT_LINK`).

- [ ] Tests first, then implement. `make check`. Commit `FGC-9: link a start.gg event from the project`.

## Manual checks (Renato, needs a real start.gg token)

- `make run` → open a project → paste the link of a finished FGC Hamburg event (e.g. `https://www.start.gg/tournament/<t>/event/<e>/overview`) → **Load matches** → the list shows every match with round, players and the characters that were reported; unreported ones are tagged.
- Close and reopen the project with the network off: the matches are still there.
- Change a result on start.gg (or use an event still running) → **Refresh** → the list updates.
- A large event (several hundred sets) loads without a "query complexity" error.

## Out of scope

- Picking a start.gg match for a marked match, and the searchable list (editor ticket).
- Building the match name in the description (description builder ticket); `matchTitle` only labels the loaded list.
- Falling back to smaller pages if start.gg ever reports "query complexity too high" for 10 sets per page.
