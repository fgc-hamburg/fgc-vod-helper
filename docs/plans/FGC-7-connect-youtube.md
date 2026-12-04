# FGC-7: Connect YouTube — Plan

**Ticket:** FGC-7 — Connect YouTube — https://linear.app/xunfosechunfos/issue/FGC-7/connect-youtube

**Goal:** From setup, the user can skip YouTube or click "Connect" on its row. The app opens Google sign-in in the browser, the browser hands the answer back to the app, and setup then shows "Connected as <channel name>". The sign-in survives restarts, renews itself, and when Google takes access away (for example the weekly sign-out while the Google project is in Testing) the row offers "Reconnect".

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md` ("First-time setup" step 3, "Parts → YouTube", "Left to the builder"). Linear doc "Setup: Google Cloud project for YouTube uploads".

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | Setup has an optional "Connect YouTube" step that can be skipped | Existing `AccountMessagesTest` (optional wording); `AppRootTest.youtube can be skipped` (Continue works with YouTube not connected); snapshot `06-setup-first-launch.png` |
| 2 | Clicking it opens Google sign-in in the browser and returns to the app when done | `YoutubeAuthTest.consent url asks for upload and channel name with pkce`; `YoutubeSignInTest` (state sequence, state mismatch, denied, offline, cancel closes the listener); `JdkLoopbackListenerTest` (real local listener receives the redirect and answers the browser); `SecureSignInSecretsTest` (RFC 7636 example); `YoutubeConnectDialogTest`; live check of Google's consent page and token endpoint with the real keys; `AppRootTest.connect youtube opens google sign-in and shows the channel`; snapshots `40-youtube-waiting.png`, `41-youtube-connected.png`; manual: real Google sign-in with `make run` (needs Renato) |
| 3 | Setup shows the connected YouTube channel name | `YoutubeAuthTest.exchange sends the code and verifier and reads the channel title`, `exchange without a channel fails`; `AppRootTest.connect youtube opens google sign-in and shows the channel`; snapshot `44-setup-youtube-connected.png` |
| 4 | The app stays signed in across restarts | `YoutubeAccountTest` (renewed on start keeping the refresh token, offline stays connected, revoked asks to reconnect, sign-out while Google answers wins); `YoutubeAuthTest.refresh …`; `AppRootTest.lost youtube access asks to reconnect`; snapshot `42-setup-youtube-reconnect.png` |
| 5 | README section explains the one-time Google setup | README "YouTube sign-in" section, reviewed |

## Approach

- **OAuth 2.0 for installed apps, loopback redirect + PKCE (S256).** Google's desktop client type has a client secret that ships inside the app (Google says it isn't treated as secret); it's still a build-time key from `GOOGLE_CLIENT_SECRET`, never committed.
- **Scopes:** `https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.readonly` (readonly is needed for `channels.list?mine=true`; matches the Linear setup doc).
- **Consent URL** `https://accounts.google.com/o/oauth2/v2/auth` with `client_id`, `redirect_uri`, `response_type=code`, `scope`, `code_challenge`, `code_challenge_method=S256`, `state`, `access_type=offline`, `prompt=consent` (so Google always returns a refresh token, also on reconnect).
- **Redirect:** `http://127.0.0.1:<free port>`, served by the JDK's built-in HTTP server (`jdk.httpserver`, added to the installer's modules). It answers the browser with a short page "You can close this tab and go back to FGC VOD Helper", then closes. After success the app brings its window to the front.
- **State** parameter is checked; a mismatch fails the attempt.
- **Token exchange / refresh:** `POST https://oauth2.googleapis.com/token`. Refresh keeps the old refresh token when Google returns none. 400/401 on refresh (e.g. `invalid_grant`) → access lost → `NeedsReconnect`. Network / 5xx → offline, stays connected.
- **Channel:** `GET https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true` → `items[0].snippet.title` (name) and `items[0].id` (accountId). No items → "This Google account has no YouTube channel."
- **On start** (`checkStatus`): refresh when the access token expires within 5 minutes (Google access tokens last 1 h, so this nearly always runs on start and notices revoked access). Otherwise trust the stored status. An `accessToken()` for uploads is left to FGC-17.
- **Placeholder dialog removed.** All three accounts now have a sign-in flow, so the "will be added in a later update" dialog (and its snapshot `08-connect-dialog.png`) is gone. An account without a flow closes the dialog at once.
- **Back to the app:** after a browser sign-in the app window is brought to the front (`AppRoot(bringToFront)`).
- **Lost YouTube access is not shown in red**, following FGC-5's rule that red is only for required accounts.
- **Logic in core:** `YoutubeAuth` (HTTP), `YoutubeAccount` (refresh on start), `YoutubeSignIn` (one attempt, reports `YoutubeSignInState`), `LoopbackListener` and `SignInSecrets` interfaces; JVM parts (`JdkLoopbackListener`, `SecureSignInSecrets` with `SecureRandom` + SHA-256) in `jvmMain`. The dialog only renders the state.

## Steps

1. `AppInfo` gains `googleClientId`, `googleClientSecret`. `Accounts.create` gains `youtubeAuth`.
2. `YoutubeAuth` + `YoutubeJson` + tests (consent URL, exchange, channel, refresh).
3. `YoutubeAccount` + tests.
4. `LoopbackListener`, `JdkLoopbackListener`, `SecureSignInSecrets` + tests (RFC 7636 test vector; real local listener).
5. `YoutubeSignIn`, `YoutubeSignInState`, `YoutubeMessages` + tests.
6. App: `YoutubeConnectDialog`, `ConnectDialog` wiring, `Main`, installer module, UI tests, snapshots.
7. README "YouTube sign-in" section.

## Out of scope

- Uploading a video (FGC-17), including `accessToken()` for API calls.
- Publishing the Google project to Production / verification (removes the weekly sign-out).
