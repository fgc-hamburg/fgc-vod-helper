# FGC-6: Connect start.gg — Plan

**Ticket:** FGC-6 — Connect start.gg — https://linear.app/xunfosechunfos/issue/FGC-6/connect-startgg

**Goal:** From setup, the user clicks "Connect" on the start.gg row, opens start.gg's developer settings from the dialog, creates a token, pastes it, and the app checks it with start.gg before saving it. Setup then shows "Connected as <gamer tag>". When start.gg stops accepting the token (expired after a year, deleted), the row says access was lost and offers "Reconnect".

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md` ("First-time setup" step 2, "Parts → start.gg"). Builds on FGC-5 (Twitch): `Account.checkStatus()`, `AccountStatus.NeedsReconnect`, `StoredAccount.markNeedsReconnect()`, `HttpClient` / `FakeHttpClient`, `BrowserOpener`, `ConnectDialog`.

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | Setup has a "Connect start.gg" step with a link to the page where the user creates their key | `StartggConnectDialogTest.link opens the developer settings`; `AppRootTest.connect start gg opens the token dialog`; snapshot `16-startgg-token.png` |
| 2 | The user pastes the key and the app checks it works before saving it | `StartggApiTest` (request shape, found / rejected / offline / errors); `StartggAccountTest.connect saves the token only after start gg accepts it`, `rejected token is not saved`, `offline token is not saved`; `StartggConnectDialogTest.connect is disabled until a token is pasted`, `shows why a token was refused`; `AppRootTest.wrong start gg token is not saved`; snapshot `17-startgg-rejected.png` |
| 3 | Setup shows the connected start.gg user name | `StartggApiTest.found reads the gamer tag`, `without a gamer tag the slug is used`; `AppRootTest.after a good start gg token setup shows the user name`; snapshot `18-startgg-connected.png` |
| 4 | A key that stops working shows a clear "reconnect" message | `StartggAccountTest.rejected token on start needs reconnect`, `offline keeps the account connected`; `AppRootTest.a start gg token that stopped working asks to reconnect`; snapshot `19-setup-startgg-reconnect.png` |
| — | Real token against start.gg | Manual (Renato): see Manual checks. No real token is available to the agent. |

## Approach

- **API.** `POST https://api.start.gg/gql/alpha`, headers `Content-Type: application/json`, `Authorization: Bearer <token>`, body `{"query":"query CurrentUser { currentUser { id slug player { gamerTag } } }"}`.
  - The agent notes say `currentUser { id gamerTag }`, but start.gg's `User` type has no `gamerTag` (it lives on `Player`), so that query would fail. Noted on the ticket.
- **Answers** (checked live on 2026-12-04: a wrong token gets HTTP 400 `{"success":false,"message":"Invalid authentication token",...}`):
  - 200 with `data.currentUser` → `Found(id, name)`. Name = `player.gamerTag` if not blank, else `slug`, else `id`.
  - 200 with `errors` → `Failed(errors[0].message)`; 200 with no user → `Failed("start.gg didn't return a user")`.
  - 401, 403, or 400 whose `message` contains "authentication" (case-insensitive) → `Rejected`.
  - Any other status → `Failed(message from body, or "HTTP <status>")`.
  - `NetworkException` → `Offline`.
- **Account.** `StartggAccount(stored, api) : Account by stored`:
  - `connect(token)` trims the token, asks start.gg, and only on `Found` saves `AccountCredential(name, token, accountId = id)` (replacing a lost one). Returns a `StartggConnectState`.
  - `checkStatus()` on app start: connected → ask start.gg; `Rejected` → `markNeedsReconnect()` (only if the stored credential didn't change meanwhile); everything else keeps the stored status. Being offline or start.gg being down never counts as lost access.
- **Dialog state** lives in core: `StartggConnectState = Entering(error: String?) | Checking | Connected(name)`. The dialog only renders it. Texts in `StartggMessages`.
- **Token field is masked** (`PasswordVisualTransformation`): the screen may be streamed.
- **Link** opens `https://www.start.gg/admin/profile/developer` through `BrowserOpener` (start.gg's docs link `start.gg/admin/profile/developer`, which redirects to `www.`). Not opened automatically: the user may already have a token.
- **Wiring.** `Accounts.create(info, store, twitchAuth, startggApi)`; `Main` shares one `JdkHttpClient` between Twitch and start.gg. Without `startggApi` the start.gg row keeps the placeholder dialog (tests that don't care).
- **Twitch polling fix (found while building).** With this ticket's new UI tests the app tests ran out of their 1 GB heap in random places. Cause: `TwitchAuth.awaitApproval` loops on `delay(interval * 1000)`, and `delay(0)` doesn't check for cancellation. FGC-5's `AppRootTest` uses interval 0 with a sign-in that is never approved, so after that test the loop kept running and recording fake requests until memory ran out. The loop now calls `ensureActive()` each round; regression test `TwitchAuthTest.cancelling stops polling even with a zero interval` reproduced the out-of-memory error before the fix. Real Twitch intervals are 5 s, so users weren't affected.
- Reconnect text reuses FGC-5's generic "Access was lost. Reconnect to keep using <name>."

## Steps

### Task 1: start.gg API and account (core)

Files (`core/src/commonMain/kotlin/de/fgchamburg/vodhelper/core/startgg/`): `StartggJson.kt` (internal DTOs), `StartggApi.kt` (`UserResult`), `StartggAccount.kt`, `StartggConnectState.kt`, `StartggMessages.kt`; `accounts/Accounts.kt`. Tests: `core/src/commonTest/.../startgg/StartggApiTest.kt`, `StartggAccountTest.kt`, `AccountsTest` (add case).

- [ ] Tests first, then implement as in Approach. `make check`. Commit `FGC-6: check start.gg tokens in core`.

### Task 2: Connect dialog and wiring (app)

Files: `app/.../StartggConnectDialog.kt` (stateless), `ConnectDialog.kt` (holds token text, runs `connect` on `Dispatchers.IO`), `Main.kt`. Tests: `StartggConnectDialogTest.kt`, `AppRootTest.kt` (accounts built with a fake start.gg), `UiSnapshots.kt` (`16`–`19`; `08-connect-dialog.png` becomes the YouTube placeholder).

- [ ] Tests first, then implement. `make check`. Commit `FGC-6: connect start.gg from setup`.

### Task 3: Docs

- [ ] README: `## start.gg sign-in` after "Twitch sign-in": no build key needed; each user creates a personal token in start.gg developer settings; tokens expire after one year, then the app asks to reconnect.

## Manual checks (Renato, needs a real start.gg account)

- `make run` → Setup → start.gg **Connect** → **Open start.gg developer settings** opens the browser on the token page → **Create new token**, copy it → paste → **Connect** → dialog says "Connected as <gamer tag>" → **Done** → row shows it.
- Paste a wrong token → "start.gg didn't accept this token…", nothing saved.
- Delete the token on start.gg, restart the app → row says access was lost and offers **Reconnect**.
- With Twitch and start.gg both connected, walk the FGC-4 project path (see Renato's comment on FGC-6).

## Out of scope

- Loading an event's matches (later ticket); it will read the token from the stored start.gg credential.
- Re-checking the token while the app stays open; a later API call that gets "Invalid authentication token" can call `markNeedsReconnect()` then.
- YouTube sign-in (FGC-7), which keeps the placeholder dialog.
