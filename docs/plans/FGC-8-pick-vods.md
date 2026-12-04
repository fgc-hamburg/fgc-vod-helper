# FGC-8: Pick an event's VODs from our Twitch channel — Plan

**Ticket:** FGC-8 — Pick an event's VODs from our Twitch channel — https://linear.app/xunfosechunfos/issue/FGC-8/pick-an-events-vods-from-our-twitch-channel

**Goal:** In an open project, the user opens "Pick VODs", sees the channel's past broadcasts (thumbnail, title, date, length, days left on Twitch), ticks the ones from one event and saves. The project shows the picked VODs in broadcast order and can be changed later; removing a VOD that has match marks asks first.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md` ("Main flow" step 2, "Project file", "Parts → Twitch", "Constraints": 7–60 day retention).

**Stacked on FGC-5** (Connect Twitch, PR #8): uses `TwitchAccount.accessToken()` / `forceRefresh()`, the stored channel ID (`AccountCredential.accountId`), `HttpClient` / `FakeHttpClient` and `Clock`.

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | In a project, the user sees the channel's past broadcasts: thumbnail, title, date, length | `TwitchVideosTest` (request, paging, field mapping, thumbnail size, errors); `VodLabelsTest` (date in the user's time zone, length); `VodPickerScreenTest.shows each broadcast with title, date, length and thumbnail`; `AppRootTest.pick vods from the channel and save them`; snapshot `16-pick-vods.png`; manual (Renato): list real VODs with a signed-in channel |
| 2 | The user ticks the VODs from one event and saves the selection to the project | `VodPickerScreenTest.ticking and saving call back`; `VodSelectionTest.save keeps download state and refreshes details`; `AppRootTest.pick vods from the channel and save them` (project store holds the picked VODs); `ProjectJsonTest` golden with `thumbnailUrl` |
| 3 | Picked VODs are always ordered by when the broadcast started | `VodSelectionTest.picked vods are ordered by broadcast start, not by pick order`, `same start orders by id`; `AppRootTest.pick vods…` (ticked newest first, saved oldest first); `ProjectScreenTest.shows picked vods in order` |
| 4 | Each VOD shows how many days are left before Twitch deletes it, when known | `VodExpiryTest` (boundaries, unreadable date → unknown); `VodLabelsTest.expiry texts`; `SettingsStoreTest`/`FileSettingsStoreTest` retention default + round trip; `SettingsScreenTest.choosing a retention calls back`; `AppRootTest.retention setting changes days left and is saved`; snapshots `16-pick-vods.png`, `19-settings-retention.png` |
| 5 | The user can change the selection later; removing a VOD warns if it has match marks | `VodSelectionTest.removals with marks`, `save drops marks on removed vods`; `VodPickerScreenTest.removal warning lists vods and marks`; `AppRootTest.changing the selection keeps picked vods ticked`, `removing a vod with marks asks first`; snapshot `18-remove-vod-warning.png` |

## Approach

### Decisions (not written down in the ticket; posted as a Linear comment)

- **Retention is an app setting** (`settings.json`, `AppSettings.twitchRetentionDays`, default **7**). Choices: 7 (most channels), 14 (Twitch Affiliates), 60 (Partners, or the channel owner has Turbo / Prime) — from Twitch's help page "On-Demand Content on Twitch". Edited in Settings, section "How long Twitch keeps past broadcasts". Default 7 is the safest guess: it warns earliest.
- **Days left** = `floor((broadcastStart + retention days − now) / 1 day)`. ≥1 → "About N days left on Twitch" ("About 1 day left…"); 0 → "Less than a day left on Twitch"; < 0 → "Twitch has probably deleted it already". Shown in the error colour at ≤ 2 days. "When known": nothing is shown when the broadcast start can't be read.
- **Removing a VOD with match marks**: on Save the app lists each removed VOD that has marks and how many ("Remove and delete marks" / "Keep them"). Confirming removes those marks too — a mark can't point at a VOD that is no longer in the project. Cancelling returns to the picker with the ticks unchanged.
- **Kept VODs** keep their download state and local file; title, start, length and thumbnail are refreshed from Twitch (a VOD picked while still live grows).
- **Picked VODs no longer on Twitch** still show in the picker, ticked, labelled "No longer on Twitch", so they can be unticked.
- **Picker order**: newest first (the event you want is usually the latest). **Project order**: broadcast start, oldest first; same start → by video ID. Start times are compared as instants, not as text.
- **Dates** are shown in the user's time zone with a fixed English pattern, e.g. `Sat 14 Nov 2026, 14:00`. Lengths: `2:05:03`, under an hour `45:10`. Display only; nothing here feeds exports.
- **Thumbnails** are loaded from Twitch's thumbnail URL at 320×180 through `ThumbnailLoader` (app); a grey box shows while loading or when there is none. Screenshots use generated colour bars, never real or AI images.
- **Twitch call**: `GET https://api.twitch.tv/helix/videos?user_id=<id>&type=archive&first=100[&after=<cursor>]`, headers `Authorization: Bearer <token>`, `Client-Id`. All pages, at most 20. 401 → `forceRefresh()` once and retry that page.

### Project model

`Vod` gains `thumbnailUrl: String = ""` after `lengthMillis`. `PROJECT_SCHEMA_VERSION` 1 → 2. A version-1 file (no `thumbnailUrl`) still loads.

### Files

core `commonMain`:
- `project/Project.kt` — `thumbnailUrl`, schema 2.
- `settings/AppSettings.kt` — `twitchRetentionDays: Int = VodExpiry.DEFAULT_RETENTION_DAYS`.
- `twitch/TwitchAccount.kt` — `fun channelId(): String?`.
- `twitch/TwitchJson.kt` — `VideosResponse`, `TwitchVideo`, `Pagination` DTOs.
- `twitch/TwitchVideos.kt` — `sealed interface VideoListResult { Listed(vods), NotConnected, AccessLost, Offline, Failed(reason) }`, `fun interface ChannelVideos { suspend fun pastBroadcasts(): VideoListResult }`, `class TwitchVideos(account, http) : ChannelVideos`, `internal fun parseTwitchDuration(text): Long`.
- `vods/VodExpiry.kt` — `DEFAULT_RETENTION_DAYS = 7`, `RETENTION_CHOICES = listOf(7, 14, 60)`, `daysLeft(broadcastStart, retentionDays, nowEpochSeconds): Int?`, `startEpochSeconds(iso): Long?`.
- `vods/VodSelection.kt` — `ordered(vods)`, `marksOn(project, vodId)`, `removalsWithMarks(project, pickedIds): List<VodMarks>`, `save(project, picked): Project`.
- `vods/VodMessages.kt` — all texts.

core `jvmMain`: `vods/VodLabels.kt` — `class VodLabels(zone: ZoneId)`: `date(iso)`, `row(vod, retentionDays, now, onTwitch)` → `VodRow`. `VodRow` (commonMain) holds ready-to-show strings.

app: `ThumbnailLoader.kt` (interface + JDK implementation with cache), `VodRowView.kt` (thumbnail + texts), `VodPickerScreen.kt` (stateless) + `VodPicker.kt` (loading / ticks / warning state), `RetentionSection.kt` (settings), changes in `ProjectScreen`, `SettingsScreen`, `AppRoot` (`Screen.PICK_VODS`), `Main`.

## Steps

1. Model: `thumbnailUrl`, schema 2, golden + v1-still-loads tests. Settings retention + tests.
2. `VodExpiry` + `VodSelection` + tests (test-first).
3. `TwitchVideos` + DTOs + `channelId()` + tests with `FakeHttpClient`.
4. `VodLabels` / `VodRow` / `VodMessages` + jvm tests.
5. App: thumbnail loader, row view, picker screen + state, project screen section, settings section, AppRoot wiring, Main. UI tests.
6. Snapshots in `UiSnapshots`, docs (README if a step changes), `make check`.

## Out of scope

- Downloading picked VODs (FGC-10), and hiding the days-left estimate once a VOD is downloaded.
- Reading the channel's real retention from Twitch (Twitch doesn't expose Turbo/Prime; the setting covers it).
- Creating match marks (editor ticket); here marks are only counted and removed.
- Setup and the Connect dialog (FGC-6 is changing those in parallel).
