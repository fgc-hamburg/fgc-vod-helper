# FGC-11: Update the download tool from settings — Plan

> For agentic workers: built task by task via `implement-ticket`, in order. Steps use checkboxes.

**Ticket:** FGC-11 — Update the download tool from settings — https://linear.app/xunfosechunfos/issue/FGC-11/update-the-download-tool-from-settings

**Goal:** When Twitch changes its site and downloading breaks, the user updates yt-dlp from Settings without waiting for a new app release. Exports (ffmpeg) are never touched, and a failed update leaves the working copy in use.

**Spec:** `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md` ("Determinism": "The app lets the user update yt-dlp from settings. That only affects downloading, not export." and "Parts → Downloader").

**Tech stack:** as FGC-2/FGC-3. No new libraries: HTTP via the JDK's `java.net.http.HttpClient`, JSON via kotlinx-serialization-json (already in core).

## Acceptance checks

| # | Scope bullet | Verified by |
|---|---|---|
| 1 | Settings shows the current yt-dlp version and a "Check for update" button | `SettingsScreenTest.shows video tool versions` (version), `shows the check for update button`, `clicking check for update calls back`, `shows update progress and result`; `AppRootTest.check for update shows the result`; snapshots `10-settings.png`, `20-settings-checking-update.png`, `21-settings-updated.png`, `22-settings-update-failed.png` |
| 2 | Updating replaces only yt-dlp; exports are not affected | `YtDlpUpdaterTest.installs the newer release into app data` (bundled folder untouched, only `tools/yt-dlp` written), `VideoToolsLayoutTest.updated yt-dlp changes only the yt-dlp path` (ffmpeg/ffprobe/VLC paths unchanged) |
| 3 | If the update fails, the previous version keeps working | `YtDlpUpdaterTest`: `a damaged download changes nothing`, `a release without our file changes nothing`, `a new copy that doesn't start changes nothing`, `a network failure changes nothing`, `a strange release name is refused`; each asserts the copy in use (`YtDlpUpdateStore.installed`) and its files are unchanged and no staging folder is left |
| 4 | When a download fails in a way that looks like an outdated tool, the app suggests updating | `YtDlpErrorsTest` (real yt-dlp error lines → true; network, expired VOD, subscriber-only, disk full → false); `ToolMessagesTest.download failed suggests updating only for outdated errors`. There is no download step yet (FGC-10); FGC-10 shows `ToolMessages.downloadFailed` (decision posted on the ticket) |

Plus: `YtDlpVersionsTest`, `Sha256SumsTest`, `VideoToolsLayoutTest.prefers the newer of bundled and updated yt-dlp`. Manual: real update against GitHub (scratch run on the dev machine, see PR).

## Approach

Decisions (posted as a Linear comment on FGC-11):

- **One click.** "Check for update" looks up the latest release and, if newer than the version in use, installs it straight away. Result text: up to date / updated to X / couldn't update (reason), the current version still works.
- **Same build as bundled.** Download `yt-dlp_macos.zip` (macOS) or `yt-dlp_win.zip` (Windows) from `https://github.com/yt-dlp/yt-dlp/releases/download/<version>/<asset>`, the folder build the app already ships (fast start). Latest version from `https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest` (`tag_name`). Checksum from the same release's `SHA2-256SUMS`.
- **Where it lives.** `<AppDataDir>/tools/yt-dlp/`:
  - `<version>/` — the unpacked folder build (`yt-dlp_macos` or `yt-dlp.exe` next to `_internal/`). Reinstalling a version that's already there goes into `<version>-1`, `-2`, …: an installed folder is never deleted or rewritten while it may be in use (self-review finding).
  - `current.txt` — the folder in use, one line. Written atomically (temp + `ATOMIC_MOVE`), only after the new folder is in place and has run.
  - `.staging-*` — temp folders during an update; always deleted, leftovers deleted by the next update.
- **Install order (all-or-nothing):** latest tag must match the yt-dlp version format (else refused: it becomes a folder name) → if not newer than the version in use → `UpToDate` → download `SHA2-256SUMS` and the asset into a staging folder → SHA-256 must match → unzip (zip-slip guarded; set the launcher executable on macOS) → run `<launcher> --version`, output must parse to the tag → rename staging folder to `<version>/` → write `current.txt` → delete other version folders (best effort: a running yt-dlp on Windows may lock one; leftovers are harmless). Any exception before the marker is written → `Failed(reason)`, marker unchanged.
- **Which copy is used.** `VideoToolsLayout` gets `ytDlpDir` (default `root/yt-dlp`). `VideoToolsLayout.withPreferredYtDlp(store, bundledVersion)` points it at the updated folder when `store.installed()` is strictly newer than the bundled version. Bundled version comes from a new BuildConfig field `BUNDLED_YT_DLP_VERSION` (= `VideoToolPins.YT_DLP_VERSION`), so the app doesn't run yt-dlp twice at start. After a newer app release bundles a newer yt-dlp, the bundled one wins.
- **Exports unaffected:** only `executable(YT_DLP)` changes; ffmpeg/ffprobe/VLC paths come from `root` as before. The updater writes only under `tools/yt-dlp`.
- **UI:** `VideoToolsSection` shows a "Check for update" button and status text under the tool list when `onCheckForUpdate` is non-null (null on unsupported OS / dev). Button disabled while working. State (`YtDlpUpdateState`: `Idle`, `Working`, `Done(result)`) lives in `AppRoot`; `Main` passes a suspend `updateYtDlp` that runs the updater on IO and re-checks the tools after an update, so Settings shows the new version.
- **Outdated-tool detection:** `YtDlpErrors.looksOutdated(output)`: true when yt-dlp's output (case-insensitive, whitespace collapsed) contains any of: "confirm you are on the latest version" (yt-dlp prints this with unexpected extractor errors, never with network errors), "please report this issue on", "unable to extract", "unsupported url", "nsig extraction failed". `ToolMessages.downloadFailed(reason, output)` appends the update hint in that case.
- Builder note: the subagent tool here can't pick Sonnet/Haiku, so the main session builds the tasks.

## Steps

### Task 1 — pure logic (core commonMain)

- [ ] `tools/YtDlpVersions.kt`: `object YtDlpVersions { fun compare(a: String, b: String): Int }` — numeric per part, missing 4th part = 0. Test `YtDlpVersionsTest`: `2026.11.23 > 2026.10.26`, `2026.10.26.1 > 2026.10.26`, `2026.10.9 < 2026.10.26` (numeric, not text), equal = 0.
- [ ] `tools/Sha256Sums.kt`: `object Sha256Sums { fun parse(text: String): Map<String, String> }` — lines `<64 hex>  <name>` (also `*name`), hex lowercased, other lines ignored. Test with real lines from 2026.10.26.
- [ ] `tools/YtDlpErrors.kt` + `YtDlpErrorsTest` as in Approach.
- [ ] `tools/YtDlpUpdate.kt`: `sealed interface YtDlpUpdateResult { UpToDate(version), Updated(version), Failed(reason) }`, `sealed interface YtDlpUpdateState { Idle, Working, Done(result) }`.
- [ ] `ToolMessages`: `CHECK_FOR_UPDATE = "Check for update"`, `CHECKING_FOR_UPDATE = "Looking for a newer yt-dlp…"`, `fun updateResult(r)`: "yt-dlp is up to date (V)." / "Updated yt-dlp to V. Downloads use the new version now." / "Couldn't update yt-dlp (R). The current version still works.", `OUTDATED_HINT = "This usually means yt-dlp is out of date. Open Settings and click \"Check for update\", then try again."`, `fun downloadFailed(reason, output)` = "Download failed: R." + (" " + hint when outdated). Tests in `ToolMessagesTest`.

### Task 2 — store, layout, updater (core jvmMain)

- [ ] `VideoToolsLayout`: `ytDlpDir: Path = root.resolve("yt-dlp")`; `companion fun ytDlpLauncher(os)`, `ytDlpAsset(os)` (`yt-dlp_macos.zip` / `yt-dlp_win.zip`); `fun withPreferredYtDlp(store: YtDlpUpdateStore, bundledVersion: String)`. Tests: `updated yt-dlp changes only the yt-dlp path`, `prefers the newer of bundled and updated yt-dlp`.
- [ ] `YtDlpUpdateStore(dir: Path)`: `installed(os): InstalledYtDlp?` (version + folder; null if marker missing/invalid/launcher missing), `install(staged: Path, version: String)`, `newStagingDir()`, `cleanUpStaging()`. Tested through `YtDlpUpdaterTest` and `withPreferredYtDlp`.
- [ ] `YtDlpReleases` interface: `latestVersion(): String`, `download(version, asset, target: Path)`. `GitHubYtDlpReleases` (JDK HttpClient, follows redirects, 30 s connect / 10 min request timeout, non-200 → IOException). Not unit-tested (network); verified by a scratch run.
- [ ] `YtDlpUpdater(store, releases, runner, os, timeout = 120 s)`: `fun update(currentVersion: String?): YtDlpUpdateResult`. `YtDlpUpdaterTest` with a fake `YtDlpReleases` that serves a zip built in the test and a fake `ProcessRunner`; cases from Acceptance checks 2 and 3, plus `up to date does nothing`, `an older latest release is not installed`, `unknown current version installs the latest`, `old version folders are removed`.
- [ ] `core/build.gradle.kts`: BuildConfig `BUNDLED_YT_DLP_VERSION`; `BuildConfigTest.bundled yt-dlp version is a yt-dlp version`.

### Task 3 — UI (app)

- [ ] `VideoToolsSection(report, update: YtDlpUpdateState = Idle, onCheckForUpdate: (() -> Unit)? = null)`; `SettingsScreen` passes them through (new params with defaults).
- [ ] `AppRoot(…, updateYtDlp: (suspend () -> YtDlpUpdateResult)? = null)`; holds `YtDlpUpdateState`.
- [ ] `Main`: store at `AppDataDir.current()/tools/yt-dlp`; `checkTools()` uses `withPreferredYtDlp`; `updateYtDlp` runs the updater with the current yt-dlp version from the report, then re-checks tools on `Updated`.
- [ ] Tests: `SettingsScreenTest` (button, callback, states), `AppRootTest.check for update shows the result`. `UiSnapshots`: snapshots 20–22.

## Self-review changes

- Any unexpected error ends as a clean failure (Settings never stays on "Looking…"); reading the checksum file and hashing the zip are covered too.
- The file download has a 10-minute limit on the whole body, not only on the answer's start.
- `--check-tools` (used by `make verify-package`) checks only the bundled tools, never an updated copy.
- A failure when yt-dlp was already missing or broken doesn't say "The current version still works".

## Out of scope

- Showing the hint on a real failed download: FGC-10 (Download picked VODs) calls `ToolMessages.downloadFailed`.
- Updating ffmpeg or the VLC engine.
- Checking the release's GPG signature (`SHA2-256SUMS.sig`); the checksum file comes from the same HTTPS GitHub release.
- Automatic update checks in the background or on start.
- Falling back to the bundled copy when an already-installed update later stops working.
- FGC-10: once downloads exist, don't remove the previous yt-dlp folder while a download started from it is running (or block updating during downloads).
- "Updated … Downloads use the new version now" is shown even if the re-check right after says the new copy is broken (it only passes the same `--version` run moments earlier).
