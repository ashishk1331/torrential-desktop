<div align="center">
  <img src="docs/banner.jpg" alt="torrential — Find films and shows. Watch them while they download." width="100%">
</div>

# torrential

A cross-platform desktop app for finding films and shows and watching
them while they download. torrential bundles the Torrential engine behind a native
Tauri v2 window. The app is a
small Tauri v2 shell around the Torrential Blood engine: it bundles the engine as
a sidecar and serves the existing web UI from loopback in a native window.

- **Website / downloads:** https://ashishk1331.github.io/torrential-desktop/
- **Releases:** https://github.com/ashishk1331/torrential-desktop/releases
- **Platforms:** macOS 14+ (Apple silicon), Windows 10/11 x64, Linux x64, Android 9+ (64-bit ARM)

## Using the app

1. Download the installer for your platform from the
   [releases page](https://github.com/ashishk1331/torrential-desktop/releases) or
   the [download page](https://ashishk1331.github.io/torrential-desktop/).
2. Open torrential. It starts its own Torrential engine if one is not already
   running, or attaches to an engine already running on the same machine.
3. Search for a film or show and play it. torrential keeps the download running
   after the window is closed and can be reopened from the tray.
4. Search torrents and add Torznab sources from the engine's own configuration.
5. Optional: connect TMDB from **Settings** to sync saved titles to your TMDB
   watchlist and add curated rows to the Search page.

### TMDB (optional)

Users can paste their own TMDB **API Read Access Token (v4 auth)** in Settings.
TMDB shows it on Account Settings → API under the developer API key section.
The token is stored privately on that computer and is never sent back to the
browser. Alternatively, an engine configured with `TMDB_READ_ACCESS_TOKEN` has
TMDB ready out of the box.

- Closing the window hides the app to the tray; downloads keep going.
- Quit from the tray menu to stop an engine started by the app.
- Start at login is opt-in from the tray menu.

## Features

- Native window for the Torrential web UI, with no browser chrome
- Bundled Torrential engine sidecar and automatic attach/spawn behavior
- Continue watching, saved titles, search, downloads, player, subtitles, casting
  and device pairing
- Tray icon, quit handling, single-instance behavior and an updater hook
- Optional TMDB user connection with curated home rows and watchlist sync
- Self-updating engine restarts handled by the shell

## Repository layout

- `README.md` — this file
- `desktop/` — Tauri v2 desktop shell
  - `src-tauri/` — Rust shell, engine supervisor, menu/tray, updater, icons
  - `ui/` — local splash and boot-error page
  - `scripts/` — engine staging and version-check scripts
  - `README.md` — build, dev, and verification guide
- `android/` — Android app (see `android/README.md`)
- `docs/` — GitHub Pages site, banner, implementation plans, and Android TV privacy policy
- `DESIGN.md` — design system

## Building from source

Full instructions, prerequisites, and verification checklists live in
[`desktop/README.md`](desktop/README.md).

Quick version:

```sh
desktop/scripts/stage-engine.sh      # Linux/macOS: stage the engine sidecar
# desktop\scripts\stage-engine.ps1   # Windows
cd desktop
cargo tauri build                    # produces platform bundles
```

For development:

```sh
cd desktop
cargo tauri dev
```

## Releases

Releases are built by GitHub Actions on tags matching `v*` using
[`.github/workflows/release.yml`](.github/workflows/release.yml). Each release
contains:

- macOS Apple silicon `.dmg` (and `.app.tar.gz`)
- Windows x64 NSIS installer
- Linux x64 `.deb` and `.AppImage`

Pushing a new tag publishes the release and its platform assets.

## Android

The Android app runs the engine on the phone itself, so films download and play
there without a computer. Get the APK from the
[download page](https://ashishk1331.github.io/torrential-desktop/), open it, and
allow your browser to install apps when Android asks. It needs Android 9 or
newer on a 64-bit ARM phone.

The app lives in `android/`. See [`android/README.md`](android/README.md) for
building and releasing it.
