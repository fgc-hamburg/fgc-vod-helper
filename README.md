# FGC VOD Helper

Desktop app for macOS and Windows that turns our Twitch tournament VODs into one YouTube-ready video with match chapters.

## Install

Download the latest installer from the [GitHub Releases page](https://github.com/fgc-hamburg/fgc-vod-helper/releases): `-apple-silicon.dmg` for Macs with an M-series chip, `-intel.dmg` for Intel Macs (Apple menu → About This Mac shows which), `.msi` for Windows.

The installers are not signed yet. So the first time you open the app:

- Mac: open the `.dmg` and drag FGC VOD Helper into Applications. Open it from Applications once; macOS says it can't verify the app, so click Done. Then go to System Settings → Privacy & Security, scroll down to "FGC VOD Helper was blocked", click Open Anyway and confirm with your password. (Since macOS 15, right-click → Open no longer skips this.)
- Windows: on the "Windows protected your PC" screen, click More info, then Run anyway.

## Develop

Requirements: JDK 21 and `make`. On Windows, run `make` from Git Bash.

1. `make setup` — creates your local `.env`. Fill in the keys (see the comments in `.env.example`). The app also runs without them.
2. `make run` — runs the app.
3. `make check` — compiles and runs all tests. CI runs the same on every pull request.

Run `make` to see every command.

## Twitch sign-in

The app signs in to Twitch with a Client ID. It has no secret. Set it up once for the whole team:

1. Go to [dev.twitch.tv/console](https://dev.twitch.tv/console) and click Register Your Application.
2. Set the OAuth Redirect URL to `http://localhost`. Set the category to Application Integration.
3. Set Client Type to **Public**. You cannot change this later.
4. Create the app, then copy the Client ID. The account that owns the app needs two-factor sign-in turned on.

Put the Client ID in two places:

- Your local `.env`: run `make setup`, then fill in `TWITCH_CLIENT_ID`.
- Releases: add a GitHub Actions secret named `TWITCH_CLIENT_ID`.

To sign in, the app shows a short code. It opens twitch.tv in your browser, where you type the code and approve the app. The app asks only for `user:read:broadcast`, a read-only permission. Twitch requires at least one, and reading past broadcasts needs none, so this is the smallest one available.

If the build has no Client ID, the Twitch row in Setup says "Not available in this build of the app". The rest of the app still works.

The full step-by-step guide is in Linear: [Setup: Register the Twitch app](https://linear.app/xunfosechunfos/document/setup-register-the-twitch-app-37eb7504fd7e).

## start.gg sign-in

start.gg needs no build key. Each user connects with their own personal token:

1. In Setup, click Connect on the start.gg row, then **Open start.gg developer settings** ([start.gg/admin/profile/developer](https://www.start.gg/admin/profile/developer)).
2. Click "Create new token", give it any description, and copy the token. start.gg shows it only once.
3. Paste it into the app and click Connect. The app asks start.gg who the token belongs to and saves it only if start.gg accepts it. Setup then shows your gamer tag.

start.gg tokens expire after one year. When start.gg stops accepting the token (expired or deleted), the start.gg row says access was lost and offers Reconnect. Being offline doesn't count: the row stays connected.

## YouTube sign-in

YouTube is optional: it's only needed to upload straight from the app. Setup lets you skip it and connect later from Settings.

The app signs in with a Google Cloud project we set up once for the whole team:

1. In [console.cloud.google.com](https://console.cloud.google.com), create a project (e.g. `fgc-vod-helper`) with a Google account the team keeps long-term.
2. APIs & Services → Library: enable **YouTube Data API v3**.
3. Google Auth Platform (older consoles: OAuth consent screen):
   - Branding: app name `FGC HH VOD Helper`, a support and a developer contact email. No logo (a logo triggers a review).
   - Audience: **External**, status **Testing**. Add every uploader's Google account as a **test user**. Only test users can sign in.
   - Data access: add the scopes `youtube.upload` (uploads) and `youtube.readonly` (to show the channel name).
4. Clients → Create client → **Desktop app**. Copy the Client ID and Client secret.

Put both in two places:

- Your local `.env`: run `make setup`, then fill in `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`.
- Releases: add GitHub Actions secrets with the same names.

Google doesn't treat a desktop app's secret as truly secret, because it ships inside the app. It still stays out of the repo.

To sign in, the app opens Google's sign-in page in your browser. After you allow access, the browser goes back to the app (to a temporary address on your own computer) and Setup shows your channel name. If your channel belongs to a Brand Account, pick it during sign-in.

Things to know while the project is in Testing:

- Google signs you out after 7 days. The YouTube row then says access was lost; click Reconnect. Publishing the project to Production (needs Google's app verification) removes this.
- Until the project passes YouTube's API audit, every uploaded video is private.

If the build has no Google keys, the YouTube row says "Not available in this build of the app". The rest of the app still works.

The full step-by-step guide is in Linear: [Setup: Google Cloud project for YouTube uploads](https://linear.app/xunfosechunfos/document/setup-google-cloud-project-for-youtube-uploads-dcad0e646e01).

### Uploading

In a project's Export section, **Upload to YouTube** exports the video and description to a folder you pick (they stay there), then uploads the video with the title and description. Private is picked by default. An upload that stops (lost connection, Pause, app closed) resumes from where YouTube stopped with **Resume upload**. The upload address is saved in `project.json`, but sign-in tokens never are. Each upload uses about 1600 of the project's 10,000 daily quota units, so about 6 uploads a day. When the quota is used up, the app says so and the upload can be resumed the next day.

## Bundled video tools

The app ships with the video tools it needs, so nobody has to install them:

- ffmpeg and ffprobe 8.1.2
- yt-dlp 2026.10.26 (folder build, so it starts fast)
- VLC engine 3.0.24 (libvlc, for the video player)

The build downloads them once (cached in the Gradle user home) and checks their checksums. The versions, URLs and checksums are pinned in `buildSrc/src/main/kotlin/de/fgchamburg/vodhelper/buildlogic/VideoToolPins.kt`. `make check` downloads the tools once (cached) and runs them in a test; `make test` stays offline and never downloads. Installers bundle the tools for the OS and CPU of the machine that builds them.

To bump a tool: change its version, URL and sha256 in `VideoToolPins.kt`, update `THIRD_PARTY_NOTICES.md`, then run `make check` and `make package && make verify-package`. `make verify-package` builds the app folder that goes into the installer and runs it with `--check-tools` and prints whether each tool is ready (no window opens). CI runs it for every installer.

On macOS, the first check after installing can take about 25 seconds while the system checks the new files.

## Release

1. Merge everything you want to release into `main`.
2. Set the new version in `gradle.properties` (`app.version=1.2.3`) through a pull request, and merge it.
3. On an up-to-date `main`, run `make release` (it uses `app.version`; or pass `VERSION=1.2.3`).
4. GitHub builds the Mac and Windows installers and publishes them on the Releases page as `fgc-vod-helper-<version>-apple-silicon.dmg`, `fgc-vod-helper-<version>-intel.dmg` and `fgc-vod-helper-<version>.msi`. Follow it under the repo's Actions tab.

Versions look like `1.2.3`, and the first number must be 1 or higher (Mac installers require it).

## How we work

Tickets live in Linear (team FGC HH, project VOD Helper v1). The design is in `docs/superpowers/specs/2026-11-21-vod-helper-v1-design.md`. Contributor and agent rules are in `CLAUDE.md`.
