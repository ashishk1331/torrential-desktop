# torrential

The Tauri v2 shell around the Torrential engine. The shell starts or attaches to
the engine, shows a small local splash/boot-error window while it waits, then
loads the engine-served web UI from loopback in the main window. The web UI is
not bundled or forked; the same engine binary as the CLI release is shipped as a
sidecar.

Targets: macOS 14+ (Apple silicon), Windows 10/11 x64, Linux x64.

## Prerequisites

All platforms:

- Rust stable (1.85+; `rustup` recommended) and Cargo.
- Tauri CLI v2: `cargo install tauri-cli --version "^2" --locked` (or use the npm
  CLI: `npm install -D @tauri-apps/cli@^2` and `npx tauri …`).
- Network access on first build for crates and the Tauri CLI.
- Python 3 + Pillow only when regenerating icons (see [Icons](#icons)).

macOS:

- macOS 14.0 or newer on Apple silicon (`aarch64-apple-darwin`).
- Xcode Command Line Tools.
- `rustup target add aarch64-apple-darwin` if building on a different host.

Windows:

- Windows 10/11 x64 with WebView2 Runtime (the Evergreen installer ships it, or
  use the Tauri WebView2 bootstrapper in the installer).
- MSVC build tools (Visual Studio Build Tools with the C++ workload) and the
  `x86_64-pc-windows-msvc` Rust target.
- PowerShell 5.1+ for `desktop/scripts/stage-engine.ps1`.

Linux (Ubuntu 22.04/24.04 baseline; Debian packages):

```sh
sudo apt-get update
sudo apt-get install -y libwebkit2gtk-4.1-dev build-essential curl wget file \
  libxdo-dev libssl-dev libayatana-appindicator3-dev librsvg2-dev \
  gstreamer1.0-plugins-base gstreamer1.0-plugins-good \
  gstreamer1.0-plugins-bad gstreamer1.0-libav gir1.2-gstreamer-1.0
```

- WebKitGTK 4.1 (`libwebkit2gtk-4.1-dev`) and GStreamer are required at build
  and runtime.
- The tray icon on GNOME needs the **AppIndicator and KStatusNotifierItem
  Support** extension (`gnome-shell-extension-appindicator`); without it use
  the app menu or window, and Quit still works from those.
- Fedora equivalents: `webkit2gtk4.1-devel`, `gstreamer1-plugins-{base,good,bad-free,libav}`,
  `libappindicator-gtk3-devel`/`libayatana-appindicator-gtk3-devel`, `libxdo-devel`,
  `openssl-devel`, `librsvg2-devel`, and the C/C++ toolchain.

## Engine staging

Tauri expects `desktop/src-tauri/binaries/torrential-<target-triple>[.exe]`
(ignored by git). Stage it before building:

```sh
# macOS arm64 / Linux x64 (run from the repository root or anywhere)
desktop/scripts/stage-engine.sh                      # latest GitHub release for this host
desktop/scripts/stage-engine.sh path/to/archive.tar.gz
desktop/scripts/stage-engine.sh path/to/torrential   # raw engine binary
```

```powershell
# Windows
desktop\scripts\stage-engine.ps1
desktop\scripts\stage-engine.ps1 -Archive path\to\torrential-x86_64-pc-windows-msvc.zip
desktop\scripts\stage-engine.ps1 -Binary path\to\torrential.exe
```

The scripts verify `<archive>.sha256` when present (downloads always verify the
published `.sha256`), extract `torrential` / `torrential.exe`, and write the
sidecar named for the host triple:

| Host / Tauri target triple | Engine release archive |
|---|---|
| `aarch64-apple-darwin` | `torrential-aarch64-apple-darwin.tar.gz` |
| `x86_64-pc-windows-msvc` | `torrential-x86_64-pc-windows-msvc.zip` (`torrential.exe`) |
| `x86_64-unknown-linux-gnu` | `torrential-x86_64-unknown-linux-musl.tar.gz` (static engine) |

Environment knobs:

- `TORRENTIAL_TAG` — download a specific release tag instead of latest (e.g. `v0.9.3`).
- `TORRENTIAL_REPO` — GitHub `owner/repo` for releases (default `nexxeln/torrential`).
- `TORRENTIAL_TARGET` — override the detected target triple.
- `TORRENTIAL_ENGINE` — at runtime, point the shell at a non-bundled engine
  binary instead of the sidecar (dev builds). The shell also searches the
  sidecar and `PATH`.

### Attaching to a dev-run engine

Run the engine yourself and start only the shell:

```sh
torrential daemon run --http-port 47919
TORRENTIAL_ENGINE=/path/to/torrential cargo tauri dev
```

The shell probes the existing engine at startup by reading
`<state>/engine-token` and sending `Hello` to `POST /engine` on loopback. If an
engine is already running it attaches to that engine and loads its URL instead
of spawning another one, so the normal engine/web dev loop stays unchanged.

Engine state is shared with the CLI/TUI (same per-user config/state/downloads
paths, or `TORRENTIAL_HOME` when set).

## Commands

Run from `desktop/` unless noted:

```sh
cd desktop/src-tauri
cargo test                  # shell unit tests
cargo build                 # compile the shell (debug)
cd ../..
cargo tauri dev             # run the dev app (from desktop/, uses staged sidecar or TORRENTIAL_ENGINE)
cargo tauri build           # signed/unsigned release bundles for the current OS
```

- `cargo tauri dev` uses `build.frontendDist: "../ui"` for the local splash page
  only; the main window loads `http://127.0.0.1:<port>/` from the engine.
- `cargo tauri build` produces `.app` + `.dmg` (macOS), NSIS `-setup.exe`
  (Windows), and `.deb`/`.rpm`/`.AppImage` (Linux, best effort for AppImage).
  Signing/notarization is configured in CI (see plan §7).
- `desktop/scripts/check-version.sh` compares the engine's
  `pkg/search/http.blood` version (when the engine source is reachable via
  `TORRENTIAL_DIR` or the first argument; otherwise desktop files only) with
  `src-tauri/Cargo.toml` and `src-tauri/tauri.conf.json` and exits nonzero on
  mismatch. Run it in CI before tagging.

### Script permissions (0755)

The shell scripts in `desktop/scripts/` must be executable:

```sh
chmod 0755 desktop/scripts/stage-engine.sh desktop/scripts/check-version.sh \
  desktop/scripts/make-icons.py
```

Git stores this mode; keep it when editing or copying the scripts (on Windows
use `git update-index --chmod=+x desktop/scripts/stage-engine.sh` if needed).

## Engine contract (desktop mode)

The shell and the engine's separate desktop PR rely on this contract:

- The shell spawns the bundled engine as `<engine> daemon run --http-port 0`
  with `TORRENTIAL_DESKTOP=1` in the environment, redirecting output to a
  bounded engine log. `--http-port 0` asks for an OS-assigned port.
- In desktop mode the engine must **not** auto-install the login service
  (launchd/systemd/Task Scheduler). Engine self-update stays enabled: when the
  engine installs an update and exits with status `75` (`RESTART`), the shell
  shows the restart splash, re-probes the token, and starts or attaches to the
  replacement engine, then reloads the web UI. It still accepts normal
  config/state/API and keeps the shared per-user paths.
- Readiness and identity come from `<state>/engine-token` (JSON
  `{"port":N,"token":"..."}`, user-only permissions) plus
  `POST /engine?version=<shell-version>&wire=0` with
  `Authorization: Bearer <token>` and body `{"op":"hello"}`; the reply is a
  4-byte big-endian length + JSON `{engine_version, wire, pid}`. `state/http-port`
  and `/api/version` are diagnostics only and are not the attach test.
- The shell polls the token and retries `Hello` (~100 ms, ~10–15 s timeout) and
  also watches the child process; a child that exits 0 because another engine
  holds `state/engine.lock` is treated as "re-probe and attach", not a crash.
- On Quit, if the engine was spawned/adopted by this app, the shell sends
  `Shutdown{asked:true}` to `POST /engine` with the current token and waits for
  exit before falling back to terminating the process. An externally started
  engine (CLI/login service) is left running and the app only attaches to it.
- Attaching to an external engine with a different `engine_version` opens the
  running engine's UI and shows a non-blocking native version-mismatch dialog
  offering to stop it and start the bundled engine. Do not kill an engine that
  may be actively playing without confirmation.
- A clean shutdown removes `state/engine-token`; the token is replaced
  atomically on each start and retained across engine restarts.

## Security model

- The remote engine-served page has **no Tauri capability**: no IPC permissions,
  no `withGlobalTauri`, no shell/opener/dialog/process plugins exposed to
  JavaScript. Native actions (tray, menus, updater, stopping the engine) are
  driven from Rust.
- Only the local splash window (`desktop/ui/index.html`, `splash` capability)
  can call the four splash commands: `splash_state`, `splash_retry`,
  `splash_open_log`, and `splash_quit`. It uses the raw
  `window.__TAURI_INTERNALS__.invoke` bridge.
- Navigation is limited to `http://127.0.0.1:<current-port>/...`, the engine
  origin. Any other URL — and new-window requests — opens externally in the
  system browser and never navigates the app webview. The shell never exposes
  the engine on LAN.
- The engine's own CSP and same-origin/CSRF/Host checks stay unchanged; the
  shell does not inject scripts or proxy API traffic.
- Sidecar binaries live inside the signed bundle (read-only/sealed on macOS);
  the shell verifies the sidecar exists and is executable before spawning.
- Logs may contain local paths/titles and stay in the user-only state/log
  directory.

## Tray, quit, and updates

- Closing the main window hides the app to the tray; the owned engine keeps
  running so downloads and phone/TV access continue. A first-run notice explains
  this. Quit from the tray or app menu stops the owned engine gracefully
  (`Shutdown{asked:true}`) and exits; an externally started engine is left
  running.
- Tray menu: Open torrential, Open Downloads Folder, Add a Device, Check for
  Updates…, Start at Login, Quit. On Linux GNOME, tray support depends on the
  AppIndicator extension; the window/menu remain available without it.
- Start at login is opt-in via the Tauri autostart plugin and starts hidden to
  tray; the engine's own login service is not installed in desktop mode.
- Whole-app updates use the Tauri updater: stop the owned engine → install a
  signed update → relaunch → start the new bundled engine. The updater
  endpoint is `https://github.com/ashishk1331/torrential-desktop/releases/latest/download/latest.json`;
  the minisign `pubkey` in `src-tauri/tauri.conf.json` is still a placeholder to
  be filled by the signing pipeline (along with the `Tauri` signing key in CI).
  Release artifacts to publish there: macOS signed `.app.tar.gz` up to update
  manifest, Windows NSIS `-setup.exe`/updater package, Linux AppImage.

## Icons

The torrential T mark from the saved logo is recolored to the app palette and
drawn in `desktop/icons/icon.svg`; icons are generated from the same geometry
with Pillow:

```sh
python3 desktop/scripts/make-icons.py
```

This writes `desktop/icons/icon.svg` and the app icons into
`desktop/src-tauri/icons/`: `icon.png` (512), `32x32.png`, `128x128.png`,
`128x128@2x.png` (256), `icon.ico` (16/32/48/64/128/256), and `icon.icns`
(PNG chunks `ic07`–`ic14`).

## Manual test checklist

Before a release, on each supported OS (real hardware or a clean VM):

- [ ] Fresh install starts the bundled engine and shows the web UI; splash shows
      "Starting the engine…" and closes on its own; error state shows message,
      detail, log path, and Retry / Open Log / Quit work with keyboard only
      (Tab/Enter/Space, visible `action` focus ring).
- [ ] With a CLI engine already running (`torrential daemon run --http-port 47919`),
      launching the app attaches to it without spawning a second engine.
- [ ] With an older/newer external engine running, the attach version-mismatch
      dialog appears; declining leaves it running, confirming stops and starts
      the bundled engine only after explicit approval.
- [ ] Search, home, title pages, downloads queue, SSE updates, subtitles, and
      device pairing all work through the engine-served UI.
- [ ] Play a real torrent: start, seek, audio, subtitles; playback of MKV and a
      multi-audio release; fullscreen (HTML Fullscreen API) and keyboard
      shortcuts; `/` focuses search; clipboard copy for `torrential get …`.
- [ ] Quit stops an app-owned engine (`SHUTDOWN`/exit, no orphan process);
      killing the shell and relaunching re-attaches or adopts the engine;
      closing the window hides to tray while downloads continue; first-run tray
      notice appears once.
- [ ] Tray menu items and app menu accelerators work (Linux GNOME/KDE tray,
      Windows, macOS); single-instance second launch raises the window; macOS
      Dock Reopen works.
- [ ] Navigation guard: external http(s) links open in the system browser, not
      in the app webview; the engine page has no Tauri IPC access; new windows
      are denied.
- [ ] Start at Login toggles autostart and starts hidden to tray; engine
      desktop-mode run creates no login service, and engine self-update remains
      enabled (an exit 75 restarts the engine and reloads the UI).
- [ ] Update check/install/relaunch flow with a signed test build (placeholder
      pubkey filled); deb/rpm updates via package manager, AppImage where
      supported.
- [ ] Clean-machine install: macOS Gatekeeper/notarization and local network
      prompt; Windows SmartScreen/WebView2; Linux clean distro dependencies.

## Linux playback risk

WebKitGTK decodes through GStreamer. H.264/AAC/HEVC availability depends on
installed plugins (`gst-plugins-base`, `-good`, `-bad`, `libav`, hardware
decoders) and the distribution. The engine converts MKV and surround audio with
ffmpeg, but if GStreamer cannot decode the chosen stream the player fails even
when the engine is healthy. Mitigations, in order:

1. **Spike first** on Ubuntu 24.04, Ubuntu 22.04, and Fedora with WebKitGTK;
   record the codec matrix and play paths.
2. **Declare dependencies** in `.deb`/`.rpm` (already in `tauri.conf.json`) and
   show actionable instructions if plugins are missing rather than a silent
   black player.
3. **Prefer a compatible desktop profile** (H.264/AAC/remux) on Linux when
   HEVC/AV1 is unsupported, using the engine's preference mechanism.
4. **Fallback** to "Open in external player" (mpv/VLC, reusing the engine's
   CLI capability) for files the webview cannot decode.
5. Treat AppImage as best-effort if it cannot reliably carry
   WebKitGTK/GStreamer; prioritize `.deb`/`.rpm` with declared dependencies.

Playback on Windows (WebView2/Chromium: H.264/AAC/VP9 good, HEVC needs the
extension, AV1 needs support) and macOS (WKWebView: H.264/HEVC/fMP4) is lower
risk but should still be exercised in the checklist above.

## Verification log

Record capability-spike results here as they are gathered per platform
(startup/attach, codecs, fullscreen, clipboard, tray, signing, clean install).

## Code signing

Follow the signing setup in [`.github/workflows/release.yml`](../.github/workflows/release.yml).
The release workflow expects these repository secrets:

- macOS: `APPLE_CERTIFICATE` (base64 `.p12`), `APPLE_CERTIFICATE_PASSWORD`,
  `APPLE_SIGNING_IDENTITY`, `APPLE_ID`, `APPLE_PASSWORD` (an app-specific
  password), and `APPLE_TEAM_ID`.
- Windows: `WINDOWS_CERTIFICATE` (base64 `.pfx`) and
  `WINDOWS_CERTIFICATE_PASSWORD`.
- Updates: `TAURI_SIGNING_PRIVATE_KEY` and
  `TAURI_SIGNING_PRIVATE_KEY_PASSWORD`.

The workflow imports the Windows certificate into the runner and sets its
thumbprint in Tauri's Windows bundle config before building.
