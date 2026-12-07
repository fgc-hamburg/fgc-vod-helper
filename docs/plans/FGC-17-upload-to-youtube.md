# FGC-17: Upload the video to YouTube — Plan

**Ticket:** FGC-17 — Upload the video to YouTube — https://linear.app/xunfosechunfos/issue/FGC-17/upload-the-video-to-youtube

**Goal:** In the project's Export section the user can pick "Upload to YouTube" instead of "Save locally". The app asks to connect YouTube first when needed, exports the video and description exactly as "Save locally" does (into a folder the user picks, where they stay), then uploads the video with the export title, the description and the chosen visibility (private by default). The upload shows progress, survives a lost connection or an app restart (YouTube's resumable upload, session address saved in `project.json`), and ends with an "Open in YouTube Studio" button.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`: "Main flow" step 6 (Upload to YouTube), "Must never happen" (publishing publicly by accident), "Constraints" (YouTube upload API: private until audit, ~6 uploads/day), "Parts → YouTube" (resumable upload), "First-time setup" step 3 (connect at the moment of the first upload).

**Base:** main at ff2d5fe (FGC-1 to FGC-16 merged: `YoutubeAccount`/`YoutubeAuth` from FGC-7, `DescriptionBuilder` from FGC-15, `VideoExport`/`ExportSection`/`lastExport` from FGC-16).

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | At export, the user can pick "Upload to YouTube" instead of "Save locally" | `ExportSectionTest.upload sits next to save locally and calls back`; `AppRootTest.upload exports to the picked folder then uploads privately and links to studio`; snapshot 110 |
| 2 | If YouTube isn't connected, the app asks to connect first | `AppRootTest.upload asks to connect youtube first` (message + YouTube sign-in dialog, nothing exported); `AppRootTest.upload is not offered without google keys` (build without keys: button off with the reason); snapshots 111, 116 |
| 3 | The app builds the video as for a local export, keeps the files locally, then uploads with the title and description | `AppRootTest.upload exports to the picked folder then uploads…` (same `ExportRequest` as Save locally, upload gets the exported video, description file and title; Show in folder still offered); `YoutubeVideoUploadTest.a new upload sends the title, description and visibility, then the video in chunks` (metadata JSON from the description file, exact bytes per chunk) |
| 4 | Visibility is "private" by default; the user can change it before uploading | `ExportSectionTest.private is picked by default and the choice calls back`; `AppRootTest.the chosen visibility is sent`; `UploadProtocolTest.metadata carries title, description and visibility`; note that YouTube keeps uploads private until Google's review (snapshot 110) |
| 5 | Upload shows progress and resumes after a lost connection or app restart | `YoutubeVideoUploadTest` (`a lost connection asks youtube where it stopped and goes on`, `a saved session resumes where youtube stopped`, `an expired session starts again from the beginning`, `gives up after the retries and keeps the session`, `server errors are retried`); `AppRootTest` (`an unfinished upload resumes after reopening the project`, `pause stops the upload and keeps it resumable`, `quota exceeded says so and can resume later`); `ProjectJsonTest` (schema 6, schema 5 file loads without an upload); `JdkHttpClientTest.sends bytes and returns response headers`; snapshots 112, 114, 115 |
| 6 | When done, the app shows a link to the video in YouTube Studio | `UploadProtocolTest.studio link`; `AppRootTest.upload exports … links to studio` (button opens `https://studio.youtube.com/video/<id>/edit`, also after reopening); snapshot 113 |
| — | Agent notes: resumable `videos.insert`, session URL in the project; clear `quotaExceeded` message; say YouTube forces private until the audit | `YoutubeVideoUploadTest.quota exceeded stops with a clear message`; `UploadMessagesTest`; snapshots 110, 114 |
| — | Tokens never reach files or logs | `YoutubeAccountTest` (`accessToken` keeps secrets in the keychain store only); `HttpRequest.toString` hides headers and body (unchanged); session address isn't a token (see decision 3) |

Manual check for Renato (needs a real channel, so not done by the agent): with real Google keys, upload a short test project as Private, pull the network cable mid-upload, plug it back and Resume; quit the app mid-upload, reopen, Resume; check the Studio link opens the video.

## Approach

### Decisions

1. **Two buttons, one flow.** "Upload to YouTube" sits next to "Save locally". It runs the FGC-16 export unchanged (same folder picker, titled "Choose where to keep the video"; same `ExportRequest`; same progress/Cancel), then uploads the written `<title>.mp4` with the title and the text of `<title>-description.txt`. The files stay in the chosen folder ("Show in folder" stays available).
2. **Connect first.** On click, the YouTube account status (`statuses[YOUTUBE]`) decides: `Connected` → go; `NotConfigured` → the button is disabled with "Uploading to YouTube isn't available in this build of the app."; anything else (not connected, access lost, still checking) → the section says "Connect YouTube first, then click Upload to YouTube again." and the existing YouTube sign-in dialog opens (`connecting = YOUTUBE`). After connecting, the user clicks Upload again (no hidden auto-start).
3. **Resumable upload (YouTube Data API v3 `videos.insert`, `uploadType=resumable`).**
   - Start: `POST https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status`, headers `Authorization: Bearer …`, `Content-Type: application/json; charset=UTF-8`, `X-Upload-Content-Length: <bytes>`, `X-Upload-Content-Type: video/mp4`, body `{"snippet":{"title":…,"description":…},"status":{"privacyStatus":"private|unlisted|public"}}`. Answer 200 with `Location` = session address.
   - The session address is handed to the app (`onSession`), which saves it in `project.json` and waits for the save **before any video byte is sent**. It's an upload address, not a sign-in token; tokens stay in the keychain.
   - Chunks of 8 MiB (a multiple of 256 KiB, as YouTube requires): `PUT <session>` with `Authorization`, `Content-Type: video/mp4`, `Content-Range: bytes <first>-<last>/<total>`. 308 + `Range: bytes=0-N` → continue at N+1 (no `Range` → 0). 200/201 → done, the body's `id` is the video ID.
   - Resume (after restart, Resume click or a lost connection): `PUT <session>` with empty body and `Content-Range: bytes */<total>` → 308 tells where YouTube stopped; continue from there.
   - Lost connection / 500, 502, 503, 504 / token refresh offline: ask where YouTube stopped and go on, waiting 1, 2, 4, 8, 16, 32, 60 s between attempts; the count resets whenever YouTube confirms more bytes. After the last wait → stopped with "Lost the connection to YouTube…", session kept for Resume.
   - 404/410 on the session (expired after about a week) → start a new session once (new `onSession`), upload from byte 0.
   - 401 → renew the access token once (`forceRefresh`) and retry; again 401 or `AccessLost`/`NotConnected` → stopped, `accessLost = true`, "YouTube access was lost. Reconnect YouTube, then resume the upload." (the app refreshes account statuses so Settings shows Reconnect).
   - 403 `quotaExceeded` → "YouTube's daily upload limit for this app is used up (about 6 uploads a day). Resume the upload tomorrow; the video stays saved on this computer." 403 `uploadLimitExceeded` → "YouTube won't take more uploads from this channel right now. Resume the upload later." Other 4xx/5xx → "YouTube refused the upload: <error.message or HTTP n>".
   - Every stop keeps the record, so the user can always Resume or Discard.
4. **Model (schema 6).** `Project.upload: UploadRecord? = null` with `UploadRecord(video, description, title, visibility = PRIVATE, sessionUrl = null, videoId = null)`; `Visibility` enum `private`/`unlisted`/`public`. The visibility the user picks is screen state only, reset to Private whenever a project opens (never carried over by accident); the record keeps the visibility of that upload so a restarted session uses the same one.
   - A successful export replaces `upload`: with the new record when uploading; with null when it overwrote the video of the existing record (same path); otherwise the old record stays.
5. **Checks before spending quota.** YouTube refuses titles over 100 characters, an empty title, descriptions over 5000 bytes (UTF-8) and `<` or `>` in either. `UploadProtocol.metadataProblem(title, description)` names the problem in plain words; Upload shows it in the error colour and doesn't start.
6. **Never public by accident.** Private is preselected; Public must be picked explicitly; the section always shows "Until Google has reviewed this app, YouTube makes every uploaded video private, whatever you pick here." Done message names the visibility asked for.
7. **States in the section.** Exporting: as FGC-16 (Cancel discards; nothing uploaded). Uploading: progress bar + "Uploading to YouTube… 3.2 of 9.8 GB (32 %)" ("Starting the upload…" before YouTube's first answer) + **Pause upload** (cancels the coroutine; session kept). Stopped/paused/not finished: message + **Resume upload** + **Discard upload** (forgets the record; YouTube drops unfinished sessions itself). Done: "Uploaded “<title>” to YouTube as a private video." + **Open in YouTube Studio** + **Show in folder**. On project open the section starts from `project.upload`: finished → the done message with the Studio button; unfinished → "The upload of “<title>” isn't finished. Resume it to continue where it stopped." with Resume/Discard. Closing the project stops a running upload (resumable later).
8. **Interfaces.** `fun interface VideoUpload` (core commonMain) — the app depends on it, tests fake it. The real one is `YoutubeVideoUpload` (core jvmMain: reads the file in chunks with `FileChannel` on `Dispatchers.IO`), talking through the existing `HttpClient` (tests use `FakeHttpClient`). `HttpRequest` gains `bytes: ByteArray?`, `HttpResponse` gains `headers` (lower-case names). Main wires a second `JdkHttpClient(Duration.ofMinutes(10))` for uploads (an 8 MiB chunk on a slow line takes longer than the 30 s default).
9. **Tokens.** `YoutubeAccount` gains `accessToken()` and `forceRefresh()` returning the existing `TokenResult` (same as `TwitchAccount`, sharing its lock so refreshes never run in parallel). The uploader takes `tokens: suspend (forceRefresh: Boolean) -> TokenResult`.

### Code

core `commonMain`:
- `project/Project.kt`: `PROJECT_SCHEMA_VERSION = 6`, `Visibility`, `UploadRecord`, `Project.upload`.
- `http/HttpRequest.kt`: `bytes: ByteArray? = null` (last constructor parameter). `http/HttpResponse.kt`: `headers: Map<String, List<String>> = emptyMap()` + `fun header(name: String): String?` (case-insensitive, first value).
- `youtube/YoutubeAccount.kt`: `accessToken()`, `forceRefresh()`.
- `youtube/VideoUpload.kt`: `UploadProgress(sentBytes, totalBytes)` (+ `fraction`), `UploadResult` (`Done(videoId)`, `Stopped(message, accessLost = false)`), `fun interface VideoUpload { suspend fun upload(record: UploadRecord, onSession: suspend (String) -> Unit, onProgress: (UploadProgress) -> Unit): UploadResult }`.
- `youtube/UploadProtocol.kt`: `START_URL`, `CHUNK_BYTES = 8 * 1024 * 1024`, `metadataJson`, `contentRange`, `statusRange`, `receivedBytes`, `videoId`, `errorReason`, `errorMessage`, `studioUrl`, `metadataProblem`.
- `youtube/UploadMessages.kt`: all texts above, `visibility(v)`, `uploading(progress)`, `done(title, visibility)`, `notFinished(title)`, `refused(reason)`.

core `jvmMain`: `youtube/YoutubeVideoUpload.kt` (`YoutubeVideoUpload(http, tokens, chunkBytes = UploadProtocol.CHUNK_BYTES, retryDelaysMillis = listOf(1_000, 2_000, 4_000, 8_000, 16_000, 32_000, 60_000))`); `http/JdkHttpClient.kt` (bytes body, response headers).

app: `ExportSection` (visibility choice, Upload button, uploading/stopped/done controls; new `ExportState.Uploading`, `Finished.studioUrl`, `Finished.resumable`), `AppRoot` (`upload: VideoUpload? = null`, connect-first, export-then-upload, resume, pause, discard, initial state from the project), `Main` wiring.

## Steps

1. **Model + HTTP plumbing.** Schema 6 (`Visibility`, `UploadRecord`, `Project.upload`); `ProjectJsonTest`: full-structure JSON shows `"upload": null` and `"schemaVersion": 6`, `a newer schema version is refused` uses 7, new `a schema 5 file loads without an upload`, round-trip of a project with an `UploadRecord` (all fields set). `HttpRequest.bytes`, `HttpResponse.headers`/`header()`; `JdkHttpClient` sends `bytes` (`BodyPublishers.ofByteArray`) and returns headers lower-cased; `JdkHttpClientTest.sends bytes and returns response headers` (local server echoes a `Location` header and reads the raw body; a `PUT` with neither body nor bytes arrives with an empty body). Commit.
2. **Tokens.** `YoutubeAccount.accessToken()` / `forceRefresh()` mirroring `TwitchAccount` (same lock as `checkStatus`; a sign-out while Google answers wins). `YoutubeAccountTest`: `a fresh access token is used as is` (no request), `an expiring access token is renewed and saved`, `force refresh renews a fresh token`, `revoked access while renewing asks to reconnect` (`TokenResult.AccessLost`, status `NeedsReconnect`), `no sign-in gives not connected`, `offline renewal gives offline`. Commit.
3. **Protocol + messages.** `VideoUpload.kt`, `UploadProtocol.kt`, `UploadMessages.kt` with `UploadProtocolTest` (exact metadata JSON for a title with quotes and a description with newlines and `–`; key order snippet→status, title→description; `receivedBytes("bytes=0-999") == 1000`, `null → 0`, malformed → 0; `videoId` from `{"kind":"youtube#video","id":"abc"}`; `errorReason`/`errorMessage` from `{"error":{"code":403,"message":"…","errors":[{"reason":"quotaExceeded"}]}}`; `studioUrl("abc") == "https://studio.youtube.com/video/abc/edit"`; `metadataProblem`: ok, empty title, 101 chars, `<` in title, `>` in description, 5001 UTF-8 bytes (e.g. 2501 × "é" + "") — each with its message) and `UploadMessagesTest` (`uploading(UploadProgress(3_435_973_837, 10_522_669_876)) == "Uploading to YouTube… 3.2 of 9.8 GB (32 %)"` using 1 GB = 1024³ bytes and rounding down, sizes under 1 GB in MB; `done("Weekly", PRIVATE)`; `visibility` labels). Commit.
4. **Uploader.** `YoutubeVideoUpload` + `YoutubeVideoUploadTest` (jvmTest, `FakeHttpClient`, a temp 600 KiB file with deterministic bytes `i % 251`, `chunkBytes = 256 * 1024`, `runTest` so waits are virtual): the cases listed in acceptance checks 3, 5 and the agent notes, plus `a refused token renews once`, `lost access stops and says so`, `a missing video stops and says so`, and that `onSession` is called before the first `PUT`. Commit.
5. **UI.** `ExportSection` + `ExportSectionTest`; `AppRoot` + `AppRootTest` (cases in the acceptance checks); `Main` wiring. Commit.
6. **Snapshots 110–116** in `UiSnapshots` (`make ui-snapshots TICKET=FGC-17`): 110 ready to upload (Private picked, note), 111 connect first, 112 uploading, 113 uploaded (Studio + Show in folder), 114 quota exceeded (Resume/Discard), 115 not finished after reopening, 116 not available in this build. Commit.
7. **README:** one paragraph under the YouTube sign-in section on uploading (private until review, quota). Commit.

## Out of scope

- Thumbnails, tags, category, playlists, "made for kids" (YouTube Studio covers them; thumbnails are a later version per the design).
- Uploading an already exported file without exporting again.
- Detecting that the exported file was changed by hand between pause and resume (YouTube rejects a size mismatch; Discard and upload again).
- Publishing the Google project / passing Google's audit (removes the forced-private lock).
- Real uploads to a channel in automated tests (manual check for Renato above).
