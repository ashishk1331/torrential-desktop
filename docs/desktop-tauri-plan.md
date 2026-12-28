# Torrential Desktop (Tauri) — Implementation Plan

Status: proposed · Target: Tauri v2 · Platforms: macOS (Apple silicon), Windows x64, Linux x64

## 1. Summary

Package Torrential as a native desktop app without forking the product. The desktop app is a thin Tauri v2 shell that owns the application lifecycle, native window, menus/tray, and updates. The existing Torrential engine — the compiled Blood binary from `pkg/` — ships as a sidecar inside the app bundle. The engine still serves the existing web UI on loopback, and the Tauri webview loads that URL directly (`WebviewUrl::External("http://127.0.0.1:<port>/")`).

This reuses 100% of the current UI and core logic:

- **UI:** the exact same compiled web app embedded in the engine (`pkg/web` → `pkg/wasm` → `pkg/assets` → `torrential`), with no second frontend build and no duplicated components.
- **Core:** the exact same engine binary released by the CLI pipeline (`pkg/release.sh` / `pkg/release.ps1`), including search, catalog, torrent engine, playback streaming, ffmpeg conversion, subtitles, casting, device pairing, downloads, and persistence.
- **State:** shared with the CLI/TUI via the existing per-user paths, so downloads, config, saved titles, watch positions, and paired devices are common to all frontends.

The shell adds only what a browser cannot: app lifecycle around the engine, a splash/boot-error view, native menus and tray, single-instance behavior, link handling, and whole-app updates.

## 2. Facts from the current codebase that shape the design

1. **The engine is a complete web server.** `torrential daemon run` serves the embedded web assets plus the full `/api/*` surface, NDJSON streams, SSE (`/api/events`), Range-capable file bytes (`/{id}/{index}/{name}`), media streaming, subtitles, and thumbnails. The web UI is already same-origin with the engine.
2. **The engine guards same-origin requests.** `pkg/daemon/http.blood` and `http_answer.blood` refuse requests made by another origin or naming another `Host`; the app CSP allows `connect-src 'self'` and `script-src 'self' 'wasm-unsafe-eval'`. Loading the engine's own URL in the webview satisfies these rules with no engine changes. Loading a separately bundled frontend from `tauri://localhost` and calling `127.0.0.1` would not.
3. **One engine per state directory, with a token-guarded local control protocol.** The engine holds `state/engine.lock` with its PID (on Windows the PID is instead written to `state/engine.lock.pid`, since the locked file cannot be rewritten). A second engine for the same state folder logs that another engine owns the state and exits 0 — the desktop shell must re-probe and attach, not treat that exit as a crash. After binding its listener and before accepting requests, the engine atomically writes `state/engine-token` with user-only permissions (`0600` on Unix; owner-only ACL on Windows), JSON `{"port":N,"token":"..."}`; this is the authoritative locator. `state/http-port` is only the last port note (written without fsync) and must not be trusted alone. `--http-port PORT` adds a fallback after the last recorded port and before the default `47919`; `0` asks for an OS-assigned fallback, and the engine uses any free port if its candidates are taken. The local control endpoint is `POST /engine?version=...&wire=...` on that port with `Authorization: Bearer <token>`, JSON body `{"op":"hello"}` or `{"op":"shutdown","asked":true}`, and a framed reply (4-byte big-endian length + JSON). `Hello` answers `{engine_version, wire, pid}` and `Shutdown{asked:true}` stops the engine; both are answered regardless of the caller's `wire` version, while other requests are refused when `wire` differs. `GET /api/version` is a simple web-facing version check, but it proves neither identity nor control access and is not the attach test.
4. **The engine has its own update and login-service behavior.** On first start for the default home (unless `TORRENTIAL_HOME` is set or `state/no-login-service` exists), the engine auto-installs a launchd/systemd/Task Scheduler login service (`service.add_at_start`). Under `updates: auto`, it installs new engine releases in the background and exits with status `75` (`service.RESTART`) for the login service to start the replacement. The login service auto-install must be suppressed for an app-managed engine; engine self-update is kept, and the shell starts or attaches to the replacement after the engine's exit `75` restart. `TORRENTIAL_HOME` currently disables the login service, but it also relocates all state to a different folder, so it is not the right desktop switch.
5. **Current production implementation.** `pkg/` (Blood, version 0.9.3 at the time of writing) is the shipping implementation and owns the release pipeline; `crates/` + `web/` are the 0.8.1 reference retained while porting finishes. The desktop plan therefore packages the Blood engine and does not need to wait for the Rust crates to be removed. (If the reference crates were used instead later, the Tauri shell and its contract would stay the same.)
6. **Existing release artifacts are platform-native.** Matrix: `torrential-aarch64-apple-darwin.tar.gz` (macOS 14+ arm64), `torrential-x86_64-unknown-linux-musl.tar.gz`, `torrential-aarch64-unknown-linux-musl.tar.gz`, and `torrential-x86_64-pc-windows-msvc.zip`. The CI checks the tag version against `pkg/search/http.blood`, verifies checksums, and expects exactly 8 files in the draft-release folder; desktop assets must not break those assumptions without updating the workflow.

## 3. Architecture

```
┌──────────────────────────── Tauri shell (Rust) ────────────────────────────┐
│ app lifecycle · single-instance · menu bar · tray · deep links · updater    │
│                                                                            │
│  ┌───────────────────────┐        ┌──────────────────────────────────────┐  │
│  │ splash / boot-error   │        │ main window                          │  │
│  │ (local, minimal HTML) │        │ WebviewUrl::External(engine_url)     │  │
│  └───────────────────────┘        │ GET http://127.0.0.1:<port>/         │  │
│                                   │ (existing HTML/CSS/JS/WASM from      │  │
│                                   │  the engine binary)                  │  │
│                                   └───────────────┬──────────────────────┘  │
│  ┌────────────────────────────────────────────────▼─────────────────────┐  │
│  │ engine supervisor: probe → attach or spawn → wait ready → monitor    │  │
│  │ graceful stop / restart · log capture · version check                │  │
│  └────────────────────────────────────────────────┬─────────────────────┘  │
└───────────────────────────────────────────────────┼────────────────────────┘
                                                    │ same-origin HTTP (loopback)
                              ┌─────────────────────▼─────────────────────┐
                              │ torrential engine (Blood sidecar binary)  │
                              │ daemon run · embedded web assets · API    │
                              │ torrents · SQLite state · ffmpeg · cast   │
                              └───────────────────────────────────────────┘
```

### Why this shape

- **No UI fork.** The engine already contains the built web app and serves it as one asset graph with the API. Any desktop-only frontend bundle would drift from the phone/TV/web UI and would require a dev server/proxy pipeline, duplicated build steps, and CSP/CSRF changes.
- **No API translation layer.** Fetch, EventSource, NDJSON streams, Range media requests, `<video>`, and clipboard all continue to work against the same origin.
- **Same core binary as CLI releases.** Every desktop release bundles the engine produced by the same tagged build; no separate networking/torrent code path.
- **Tauri only where it adds value.** Native window, menus, tray, updater, code signing, and process supervision live in Rust. The webview stays unprivileged: the remote page gets no general Tauri IPC capabilities.

### Rejected alternatives

| Alternative | Why rejected |
|---|---|
| Bundle React/Blood UI as Tauri `frontendDist` and call the engine at `127.0.0.1:47919` | Different origin → engine refuses CSRF/Host/Origin checks; CSP `connect-src 'self'` blocks API/SSE/media; needs a proxy and relaxed security; duplicates build output and can drift from the engine-served UI. |
| Write a new native desktop UI | Duplicates months of UI work and breaks the requirement to reuse the same UI elements and design system. |
| Embed libtorrent/engine logic directly in the Tauri Rust process | The engine is the Blood codebase with its own threading, HTTP server, state and release pipeline. Wrapping the binary is smaller, safer, and keeps one core. |
| Run as a Tauri sidecar without a window, opening the system browser | Does not deliver a real desktop app (icon, window, menus, updates, no browser chrome). The Tauri webview is strictly better while loading the same URL. |

## 4. Tauri shell design

### 4.1 Suggested layout

```
desktop/
  src-tauri/
    Cargo.toml
    tauri.conf.json
    capabilities/
      default.json            # local splash window only; no remote IPC grants
    icons/                    # generated from the desktop app mark (see Icons and identity)
    src/
      main.rs                 # Tauri builder, plugins, menu/tray, lifecycle
      engine.rs               # supervisor: locate sidecar, probe, spawn, attach, stop
      window.rs               # splash + external main window, navigation guard
      paths.rs                # resolve engine state paths / engine-token / logs
      menu.rs                 # app menu, tray menu, accelerators
      updater.rs              # update check/install prompts; stop/relaunch coordination
      platform/               # macOS/Windows/Linux specifics (signals, no-window flags)
    binaries/                 # generated sidecars (gitignored): torrential-<target-triple>[.exe]
  ui/                         # tiny splash/boot-error HTML only; NOT the app UI
  README.md                   # dev/build/signing instructions
```

- Tauri v2 crate name: `torrential-desktop`; bundle identifier `dev.torrential.desktop`.
- `tauri.conf.json`: `productName: "Torrential"`, `version` synchronized with the engine, `build.frontendDist: "../ui"` (local splash only), `bundle.externalBin: ["binaries/torrential"]`, `app.windows: []` (windows are created programmatically after engine readiness), `app.withGlobalTauri: false`.
- Plugins (Rust-side use; no frontend IPC permissions granted):
  - `tauri-plugin-single-instance` — second launch focuses/shows the existing window.
  - `tauri-plugin-shell` — resolve/spawn the bundled sidecar from Rust (`externalBin`), not from the webview. No shell permissions are granted to any window.
  - `tauri-plugin-opener` — open external links and folders (downloads dir, config dir) with OS handlers.
  - `tauri-plugin-dialog` — confirmation prompts for replacing a running version-mismatched engine, update prompts.
  - `tauri-plugin-window-state` — remember size/position; restore maximized.
  - `tauri-plugin-autostart` — optional launch-at-login (starts hidden/minimized to tray).
  - `tauri-plugin-updater` — signed whole-app updates.
  - `tauri-plugin-process` (or built-in app restart) — relaunch after update.
  - Built-in tray icon API (`tray-icon` feature), not an external plugin.
- Capabilities: the local splash window gets only core window operations. The remote engine origin is **not** added to any capability, no Tauri v2 remote capability URLs (`remote.urls`) are used, and shell/opener/dialog/process permissions are not exposed to JavaScript — those plugins are invoked only from Rust menu/event handlers. The web UI needs zero Tauri APIs.

### 4.2 Engine supervisor

State machine on startup:

1. **Resolve paths** exactly as the engine does for the current user (shared `Paths`: config, state, cache, runtime, downloads). The shell should not invent a separate app-data home; desktop and CLI must see the same engine, downloads, and settings. For reading the port, prefer the same logic as the CLI (`TORRENTIAL_HOME` override if set, otherwise platform defaults). If `TORRENTIAL_HOME` is set in the environment, honor it consistently for the sidecar and port lookup.
2. **Probe for an existing engine:** read `state/engine-token` and send `Hello` to `POST http://127.0.0.1:<port>/engine?version=<shell-version>&wire=0` with `Authorization: Bearer <token>` and a short timeout (e.g. 1–2 s); `Hello` is answered regardless of the `wire` value, so `0` is fine for probing. Use the port and token from `engine-token`; do not fall back to `state/http-port` or `/api/version` for identity. If `Hello` succeeds, an engine is already running — **attach** to it and open the main window on its URL.
   - Compare `engine_version` from `Hello` with the shell's bundled engine version; record `Hello.pid` for diagnostics/ownership checks.
   - Same version: proceed silently.
   - Different version: open on the running engine but show a non-blocking native banner/dialog offering to stop it and start the bundled engine (do not kill an engine that is actively playing unless confirmed). If the running engine is a CLI-installed login service, explain that quitting this app will leave it running.
3. **If no engine answers, spawn the bundled sidecar** in foreground child mode:
   - Command: `<sidecar> daemon run --http-port 0` with desktop environment flag (see 4.3) and no inherited console window on Windows (`CREATE_NO_WINDOW`).
   - Redirect stdout/stderr to a bounded log file in the app log/state directory (rotate like `engine.log`).
   - Poll for readiness: re-read `state/engine-token` and retry `Hello` on its port (the engine writes the token after binding but before its accept loop starts, and generates a new token each start, so keep retrying until the timeout; ~100 ms interval, ~10–15 s timeout). Also watch the child process: if it exits, read `state/engine.error` / log tail and show a boot-error window with "Retry", "Open log", and "Run CLI to diagnose".
   - A race with another engine starting is resolved by the existing `engine.lock`: if the child exits 0 because another engine owns the lock, re-probe and attach rather than showing an error.
4. **Main window:** once `Hello` has succeeded, create/show `WebviewWindowBuilder` with `WebviewUrl::External` and the loopback URL from `engine-token`/`Hello` (`http://127.0.0.1:<port>/`, always IPv4 literal 127.0.0.1, never `localhost` or LAN address). Close the splash. Title initially "Torrential"; the web UI updates `document.title` itself.
5. **Monitor** the child (and, if attached, optionally poll `Hello` periodically):
   - Child exits unexpectedly while app is open → show boot-error/reconnect state with Retry; do not silently show dead window.
   - If an attached external engine disappears → offer Retry / Start bundled engine.
   - The web UI already reconnects its SSE/event streams and shows "engine lost" states; the shell handling is for the process-level failure.
6. **Shutdown policy:**
   - **Default desktop UX:** closing the main window hides/minimizes to the tray and keeps the app and its owned engine running, so downloads and phone/TV access continue. A first-time notice explains this and that "Quit" from the tray/menu fully exits.
   - **Quit** (menu, tray, Cmd+Q/Alt+F4 with explicit quit): if the engine was spawned by this app, ask it to stop gracefully by reading the current `state/engine-token` and sending `Shutdown{asked:true}` to `/engine` (the same path `torrential engine stop` uses; it works regardless of wire version and lets the engine save state). Wait for the child to exit (timeout ~5–10 s), then terminate the process as fallback. If attached to an external engine, leave it running.
   - **App update/relaunch:** stop the owned engine, install update, relaunch. Do not modify engine files inside the bundle.
   - **Crash recovery:** if the shell dies and the engine child survives, next launch probes, attaches, and can adopt/stop it on Quit using a small owner marker file in state (pid of engine + pid of shell); stale markers are ignored. Clean shutdown removes the marker.
7. **Start at login (optional):** `tauri-plugin-autostart` launches the app hidden to tray; the supervisor starts the engine, so the device remains reachable after login. This replaces the CLI login service for desktop-managed engines. Do not install a second launchd/systemd/Task Scheduler engine service when the app is managing the engine; if the user already has a CLI engine service running, attach to it instead of creating a duplicate.

### 4.3 Minimal engine changes (Blood, separate PR)

Keep engine changes small and independently testable; no networking/API changes are needed.

1. **Desktop-managed mode flag** (e.g. `TORRENTIAL_DESKTOP=1`, or a hidden `--desktop` flag on `daemon run`):
   - Do **not** call `service.add_at_start` (user manages background start through the desktop app).
   - Keep engine self-update enabled. When the engine installs an update and exits with status `75` (`RESTART`), the shell treats that exit as a restart: it re-probes `state/engine-token` and starts or attaches to the replacement engine, then reloads the main window. (Keep the user's `config.yaml` untouched; do not rewrite `updates`.)
   - Still accept normal config/CLI state and API.
2. **Stable readiness contract:** keep `state/engine-token` as the authoritative locator and the `/engine` protocol (`Hello` / `Shutdown{asked:true}`) as the readiness, version, and control contract; verify that `--http-port 0` produces a fresh token file and that `Hello` replies after bind and reports `{engine_version, wire, pid}`. The engine already logs a parseable startup line (`engine <version> started, pid <pid>, web app and players http://127.0.0.1:<port>`); treat that and `state/http-port` as diagnostics only. Keep atomic replacement of `engine-token` on start, removal on clean stop, and retention across update restarts so clients wait for the replacement (already done).
3. **Graceful stop path on Windows without a console:** verify `Shutdown{asked:true}` over loopback using `engine-token` works against a child spawned without a console, and that `torrential engine stop` uses the same protocol path. Keep process termination as a shell-side fallback only; add a regression test for the no-console child if needed.
4. **Desktop playback profile (optional, later phase):** allow the desktop shell to set initial playback preferences (e.g. prefer H.264 if WebView cannot decode HEVC) via existing setup/config mechanisms, or add a one-time capability probe. This is only needed if the platform webviews prove limited (see §6).
5. **Tests:** engine unit tests for desktop mode: no service added, no update install, normal state lock, `engine-token` write/readiness, and protocol `Shutdown{asked:true}`; CLI tests continue to pass with flag unset.

### 4.4 Window, navigation, and native integration

- **Navigation guard:** intercept `on_navigation`; allow only `http://127.0.0.1:<current-port>/...` (the engine origin). Any other URL (e.g. GitHub release links in update notices) opens in the system browser via the opener plugin and returns `false` to prevent navigating the app webview. New-window requests are denied and opened externally if they are http(s).
- **HTTP is acceptable on loopback:** `127.0.0.1` is treated as a trustworthy origin by WKWebView, WebView2, and WebKitGTK; this matches how the web app already runs locally. Do not expose the engine on LAN via the shell.
- **Window:** default ~1200×800, min ~720×520 (player and title page remain responsive), restore last geometry, remember fullscreen. On macOS use standard traffic-light window and app menu; on Windows/Linux normal frame. Set dark background `#14120f` before content paints to avoid a white flash; splash uses the same `paper` color and `InterVariable` if available or system sans.
- **Fullscreen and media:** verify HTML `requestFullscreen()`/`webkitEnterFullscreen` behavior in each webview. If a platform webview blocks page fullscreen, intercept the existing player fullscreen key/button path via a minimal native command or menu accelerator; prefer fixing at the webview/platform layer without forking the player. Check autoplay, PiP (optional), Wake Lock (optional; shell may stub if unsupported), clipboard write (for `torrential get …` commands), and volume keys.
- **Native menus:**
  - macOS: standard App menu (About, Check for Updates…, Hide, Quit; no Settings item until a desktop settings surface exists), Edit (Undo/Cut/Copy/Paste/Select All — required for text fields in WKWebView), View (Reload, Actual Size/Zoom, Toggle Full Screen, Developer Tools in dev builds), Window, Help.
  - Windows/Linux: File (Open Downloads Folder, Add a Device…, Quit), View (Reload, Full Screen), Help (Check for Updates, About, Open Logs).
  - "Add a Device" can open the app at `/devices` by evaluating/ navigating to the known loopback URL with that path (shell knows URL; allowed origin). Equivalent to clicking Devices. No JS bridge needed.
- **Tray menu:** Open Torrential, Open Downloads Folder, Add a Device, Check for Updates…, Start at Login (checkbox), Quit. Linux GNOME requires an AppIndicator extension; fallback is standard window + menu; test tray on GNOME/KDE and document dependency. Tray icon should use the monochrome template image on macOS.
- **Single instance:** second launch focuses the existing window (or reopens hidden window from tray). Handle macOS `Reopen` event (Dock click).
- **File association / deep links (later, optional):** `.torrent` files could be opened via the engine's existing add-torrent/play path once an API route exists; do not block MVP on it. `torrential://` URLs are a similarly deferred nice-to-have.
- **Accessibility:** menus/tray have labels; webview inherits the existing UI's ARIA/focus handling. Ensure native menu accelerators do not swallow `/`, player keys, or Space when the webview needs them; keep Cmd/Ctrl shortcuts in native menu and single-key shortcuts in the page.

### 4.5 Security model

- The remote page is untrusted with respect to Tauri APIs: no IPC capability, no `withGlobalTauri`, no shell plugin exposed to JS. All native actions (tray, file open, update, stop engine) are triggered by Rust menu handlers or OS events, not by page scripts.
- The page origin is constrained to loopback engine; navigation guard blocks others. External links open in browser.
- Engine remains loopback + existing pairing flow; its own CSP and CSRF/Host checks remain active and unmodified. The shell does not inject scripts or relax CSP. If any future feature needs an injected bridge, it must be scoped to the engine origin and limited to a few explicit commands — avoid becoming a general IPC proxy.
- Sidecar binaries live inside the signed app bundle; the shell verifies the sidecar exists and is executable before spawning. Never extract or overwrite engine binaries in user-writable locations for an app-managed engine.
- Logs: engine logs may contain local paths/titles; keep in the standard app/state log location with user-only permissions.

### 4.6 Updates

- Tauri updater owns desktop updates. Use signed update artifacts (minisign key in CI secrets, public key in `tauri.conf.json`) and HTTPS endpoint (GitHub Releases `latest.json` or a static manifest).
- Engine self-update stays enabled. When the engine exits with status `75` (`RESTART`) after installing an update, the shell restarts or reattaches to the replacement engine and reloads the main window. If an existing external engine (CLI service) is running, its own updater is independent; the desktop app may show version mismatch notices but never modifies it.
- Update flow: check (startup + periodic, menu action), notify user (or silent download depending on preference), on install: stop app-managed engine gracefully → install signed update → relaunch → supervisor starts new engine. Preserve `.app`/installer conventions:
  - macOS updater artifact: signed `.app.tar.gz` (updater) alongside `.dmg` for manual install.
  - Windows: NSIS installer (updater-compatible `-setup.exe` or `.nsis.zip` as Tauri requires) plus MSI optional.
  - Linux: AppImage auto-update where supported; `.deb`/`.rpm` packages update through package manager. Make the UI state update mechanism per format.
- Do not bundle a second auto-updater in the engine for desktop mode.

## 5. Webview engine and platform packaging

| Area | macOS | Windows | Linux |
|---|---|---|---|
| Webview | WKWebView (Safari engine) | WebView2 (Chromium; Evergreen) | WebKitGTK 4.1 |
| Minimum | macOS 14.0, Apple silicon (match engine) | Windows 10 x64+ | 64-bit Linux; baseline Ubuntu 22.04/24.04 + Fedora; test distribution |
| Engine artifact | `torrential-aarch64-apple-darwin` | `torrential-x86_64-pc-windows-msvc.exe` | `torrential-x86_64-unknown-linux-musl` (static; named for Tauri's host sidecar triple `x86_64-unknown-linux-gnu`) |
| Bundle formats | `.app` + `.dmg`, signed updater `.app.tar.gz` | NSIS `-setup.exe` (recommended), optionally MSI | `.deb`, `.rpm`, `.AppImage` |
| Signing | Developer ID Application, hardened runtime, notarization + stapling; entitlements minimal | Authenticode on app exe and sidecar; timestamp; EV/OV certificate | Optional GPG/checksums; distro signing if packaged |
| Update path | Tauri updater | Tauri updater (NSIS) | AppImage updater; deb/rpm via repo/package manager |
| Notable platform items | macOS 15+ local network privacy prompt (pairing/casting) → `NSLocalNetworkUsageDescription`, test child engine LAN access; hardened runtime + WKWebView WASM/media; Intel Mac not in current engine matrix unless added | WebView2 runtime bootstrapper in installer; no console window for sidecar; static CRT engine already; Defender/SmartScreen reputation; per-user install | WebKitGTK/GStreamer codecs are the main risk (see §6); `webkit2gtk-4.1` dependency; AppIndicator for tray on GNOME; avoid bundling system codecs illegally; build on older glibc baseline if supporting Ubuntu 22.04 |

### Icons and identity

The repository has no brand app icon today (`pkg/web/icon.blood` holds Heroicons paths, and the web pages use a blank `data:` favicon). Design a dedicated vector mark in the same warm palette, then generate app icons (`.icns`, `.ico`, PNG set, tray template icons) from it. Keep the engine's wordmark and UI unchanged.

### Linux playback risk (highest technical risk)

WebKitGTK uses GStreamer; H.264/AAC/HEVC availability depends on installed GStreamer plugins (`gst-plugins-good`, `bad`, `libav`, hardware decoders) and distribution. The engine converts MKV and surround audio with ffmpeg, but if GStreamer cannot decode the chosen stream, playback fails even though the engine is healthy. Mitigations, in order:

1. **Spike first:** test the existing `/api/stream`/`<video>` path on Ubuntu 24.04, Ubuntu 22.04, and Fedora with WebKitGTK; record which codecs play in the engine's existing formats.
2. **Document and declare dependencies** in `.deb`/`.rpm` (`gstreamer1.0-plugins-base`, `-good`, `-bad`, `-libav`, `gstreamer1.0-libav`, `gir1.2-gstreamer-1.0` etc. as required by testing). Detect missing plugins at startup in the shell or engine and show actionable instructions instead of a silent black player.
3. **Prefer a compatible desktop profile:** use the engine's existing preference/capability mechanism to prefer H.264/AAC streams on Linux desktops (and/or force engine remux/transcode path) rather than HEVC/AV1; verify with real releases.
4. **Fallback:** offer "Open in external player" (engine already supports mpv/VLC/IINA play in CLI; reuse that capability) for files the webview cannot decode. This preserves playback without compromising the web UI.
5. **Baseline decision:** if AppImage cannot reliably carry WebKitGTK/GStreamer on target distros, prioritize `.deb`/`.rpm` with declared dependencies and treat AppImage as best-effort. Do not switch away from Tauri just for Linux until the spike shows a blocker; if Tauri/WebKitGTK cannot meet the playback bar on supported distros, revisit only then.

### Windows playback risk

WebView2 (Chromium) handles H.264/AAC/VP9 well. HEVC requires the HEVC Video Extensions (often paid) and hardware; AV1 requires hardware/software support. Ensure engine's existing source-selection preferences don't choose unsupported codecs; prefer H.264 on Windows when HEVC probe fails. Test fragmented MP4 streaming + MSE/native video path.

### macOS playback risk

WKWebView handles H.264/HEVC and fragmented MP4 on modern Apple silicon; verify `/api/stream`, thumbnails, fullscreen, WebAssembly under hardened runtime, and local network access for pairing/casting. macOS 14 minimum matches the engine. If notarization or local network prompt blocks the engine child, adjust Info.plist/entitlements (do not disable the sandbox/hardened runtime broadly).

## 6. Capability spike (do this before building the full shell)

Timebox: 2–4 days. Build a throwaway Tauri v2 app that spawns a real engine binary, loads `http://127.0.0.1:<port>/`, and verifies on all three OSes (real hardware/VM):

- App startup, sidecar path resolution, port discovery, engine attach/stop.
- Search, home/title pages, SSE download updates, subtitle fetch, device pairing page.
- Video: `/api/stream` playback, seeking, audio, embedded subtitles, thumbnail preview; determine codec matrix per webview.
- Fullscreen (HTML Fullscreen API), PiP availability, Wake Lock, clipboard copy, file download (`torrential get` command copy), keyboard shortcuts, `/` focus, pointer lock not needed.
- WASM app loads under production CSP (`wasm-unsafe-eval`) and macOS hardened runtime.
- Tauri external URL navigation guard; links open externally; no accidental IPC exposure.
- Tray behavior on Linux GNOME/KDE, Windows, macOS; menu accelerators.
- macOS notarization with nested signed sidecar; local network prompt when engine listens on LAN; Windows WebView2 bootstrapper on clean Win10; Linux clean-machine AppImage/deb.

Record results in `desktop/README.md`; adjust §5 mitigations before committing to the packaging matrix.

## 7. Build, CI, and release integration

### Sidecar staging

Tauri expects `externalBin` entries named `binaries/torrential-<target-triple>[.exe]` (the bundler strips the suffix into the app). Map engine artifacts to Rust host triples:

| Tauri target triple | Engine release archive |
|---|---|
| `aarch64-apple-darwin` | `torrential-aarch64-apple-darwin.tar.gz` |
| `x86_64-pc-windows-msvc` | `torrential-x86_64-pc-windows-msvc.zip` (rename `torrential.exe` → `torrential-x86_64-pc-windows-msvc.exe`) |
| `x86_64-unknown-linux-gnu` | `torrential-x86_64-unknown-linux-musl.tar.gz` (static engine; only the filename uses the host triple) |

A script `desktop/scripts/stage-engine.sh` (and `.ps1`) downloads or accepts a path to the engine archive, verifies `.sha256`, extracts `torrential[.exe]`, and places/renames it into `desktop/src-tauri/binaries/`. CI uses the already-built release artifacts, so desktop never recompiles the engine.

### Version synchronization

- Keep `pkg/search/http.blood` as the single version source.
- Tauri `Cargo.toml` and `tauri.conf.json` version must equal it. Add a CI check (`scripts/check-version.sh`) and a small sync script; release commit already bumps `pkg/search/http.blood` and tag `vX.Y.Z`. Desktop bundle version = same `X.Y.Z`.
- `Hello.engine_version` from the running engine is compared with the shell's compile-time version; mismatch triggers the attach dialog described above.

### Release workflow changes

Extend the existing tag-driven `.github/workflows/release.yml` (or call a reusable `desktop.yml`) so one tag produces both CLI and desktop assets:

1. Existing `build` / `windows` jobs produce engine archives.
2. New `desktop` matrix jobs run after engine builds (native runners: `macos-15` arm64, `windows-latest`, `ubuntu-22.04` or `ubuntu-24.04` pinned for baseline) and:
   - install Rust/Tauri CLI and Linux webkit2gtk build deps;
   - stage the matching engine artifact as a sidecar;
   - run `cargo test` for shell logic and `cargo tauri build`;
   - sign (macOS Developer ID + notarize + staple `.dmg`/`.app`; Windows Authenticode on app and sidecar), produce bundles and updater signatures;
   - upload artifacts (DMG, `.app.tar.gz`, NSIS `.exe`, `.deb`, `.rpm`, `.AppImage`, signatures, checksums).
3. Update the `draft` job:
   - It currently checks `ls | wc -l = 8` and `sha256sum -c ./*.sha256` over all files in `dist`. Either keep desktop assets in a separate subdirectory or adjust the count/checksum step so existing CLI archive verification stays strict and desktop files are verified separately.
   - Upload desktop assets and the generated `latest.json` updater manifest to the same draft release. Ensure `install.sh`/`install.ps1` still pick only the CLI archives by name (they do if names match existing patterns; verify).
   - Keep existing `runs` smoke tests and `install.yml` unchanged.
4. PR/workflow triggers: add `desktop/**`, `DESIGN.md` (docs only, no build), and workflow files to path filters. A PR job should at least compile the shell and run unit tests on all three OSes (no signing needed on PRs; use `--debug` or unsigned builds where the platform allows; macOS unsigned app build works for compile check, Windows/Linux too).
5. Secrets/variables: `APPLE_CERTIFICATE`, `APPLE_CERTIFICATE_PASSWORD`, `APPLE_SIGNING_IDENTITY`, `APPLE_ID`/`APPLE_PASSWORD`/`APPLE_TEAM_ID` (or App Store Connect API key), `WINDOWS_CERTIFICATE`/password or certificate thumbprint, `TAURI_SIGNING_PRIVATE_KEY`/password for updater minisign, optional `LINUX_GPG_KEY`. Document rotation and keep signing only on tag builds; forks/PRs produce unsigned artifacts.
6. Nightly/pre-release channel optional: same pipeline with separate updater endpoint/tag, off by default.

### Dev workflow

- Build engine locally (`pkg/wasm/build.sh`, `pkg/assets/embed.sh`, `blood build cli.main -o …` or `pkg/release.sh`); or run an existing engine.
- `TORRENTIAL_ENGINE=/path/to/torrential cargo tauri dev` (shell finds engine via env override, otherwise sibling sidecar or `PATH`). Shell can attach to a developer-run engine (`torrential daemon run --http-port 47919`) so most UI work uses the existing engine/Web dev loop unchanged.
- `desktop/README.md` documents prerequisites per OS (Rust, Tauri CLI v2, WebView2/WebKitGTK deps), `cargo tauri build`, and manual test checklist.

## 8. Testing strategy

- **Shell unit tests (Rust):** `engine-token` discovery and parsing, URL parsing/origin allowlist, `Hello` request/reply framing and error handling, attach-vs-spawn decision, version comparison, `Shutdown{asked:true}` command, tray/menu state, updater manifest parsing, log rotation, process adoption marker.
- **Blood engine tests:** desktop mode flag (no login service; self-update enabled), clean shutdown, `--http-port 0` + `engine-token` + `Hello`, existing full test suite unaffected when flag unset.
- **Integration/smoke per OS:**
  - Scripted: build/package artifact, launch engine sidecar, assert `Hello` (and the web page's `/api/version`), launch shell in smoke mode (env var) with a test engine, verify window loads the URL, quit sends `Shutdown{asked:true}` and stops the owned engine.
  - Tauri WebDriver (`tauri-driver`) where supported (Linux/Windows) for navigation guard/startup; macOS manual/scripted checklist.
  - Existing web UI tests and engine tests remain the correctness net for UI and core behavior; the shell must not need UI changes.
- **Manual matrix before each release:** clean install, first-run engine start, existing CLI engine attach, quit behavior (tray vs quit), login autostart, search/title/play with real torrent, MKV + subtitles + audio track, seek, fullscreen, phone pairing, TV casting, update check/install/relaunch, uninstall cleanup, macOS Gatekeeper/notarization on clean machine, Windows SmartScreen/WebView2, Linux clean distro playback.
- **Performance:** measure cold start to first playable frame (engine spawn + webview first paint), bundle sizes, memory/CPU during playback compared with browser + CLI; optimize splash timing/sidecar startup only if needed.

## 9. Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| WebKitGTK codec/GStreamer gaps on Linux | Playback fails or is inconsistent across distros | Capability spike first; declare distro dependencies; prefer H.264/remux profile; fallback external mpv/VLC; document supported distros; consider deb/rpm primary, AppImage best-effort |
| Engine self-update conflicts with signed app bundle | Broken signatures, corrupted updates, split versions | Login service auto-install is disabled in desktop mode; engine self-update is kept and the shell restarts/reattaches on exit 75; Tauri updater replaces the app bundle atomically |
| Existing CLI engine or login service vs desktop engine | Duplicate/lock conflicts, confusing version mismatch | Attach-or-spawn with state lock; show version dialog; leave external engines untouched; desktop mode prevents adding new login services; share state intentionally |
| macOS notarization/hardened runtime with sidecar, WASM, local network | App blocked or pairing/casting broken | Sign nested sidecar with same identity; minimal entitlements; notarize/staple whole app; test on clean machine; include `NSLocalNetworkUsageDescription`; verify engine LAN/TV discovery from child process |
| Windows missing WebView2 / unsigned warnings | Install friction | Tauri WebView2 bootstrapper/silent install; NSIS per-user; Authenticode sign app + sidecar; test clean Win10 image |
| Same-origin/CSP assumptions break if UI bundled separately | Blank app/API failures | Load engine-served URL directly; navigation guard only; no proxy; keep engine CSP unchanged |
| Webview feature gaps (fullscreen, PiP, Wake Lock, clipboard) | Player controls degrade | Spike and address per platform; preserve keyboard shortcuts; use native fallback only if necessary; no UI fork |
| Tray/GNOME AppIndicator support | Background/minimize-to-tray unclear | Detect availability; document AppIndicator dependency; menu remains accessible from window; explicit Quit |
| Shared state with older CLI browsing/engine version | API mismatch/data issues | Engine already guards protocol/wire version; attach dialog on version mismatch; state lock; never downgrade silently |
| Large bundle size / slow startup (engine + webview) | Perceived as heavy | One engine binary + small shell; measure startup; show instant splash; no duplicate web assets; avoid unnecessary plugins |
| Release pipeline regressions (draft asset count, installers) | Existing releases or install scripts break | Separate desktop artifact folder or update draft count/checksums explicitly; keep CLI asset names identical; run existing release/install workflows on a dry run |
| Signing credentials/notarization CI setup | Release blocked | Start certificate/notarization setup in Phase 0; document rotation; allow unsigned PR builds; test tag dry-run via workflow_dispatch |

## 10. Phased milestones

### Phase 0 — Decisions and capability spike (2–4 days)

- Confirm defaults in §11 (shared state, tray behavior, Linux baseline).
- Run §6 spike on macOS, Windows, Linux with a build of the existing engine.
- Verify Apple/Windows signing accounts and CI secret strategy.
- Exit criterion: all three platforms can spawn the engine, load the real web UI in Tauri, play a real video (or documented codec fallback), and quit cleanly.

### Phase 1 — Engine desktop mode (2–3 days, Blood)

- Add desktop-managed mode flag: suppress login service auto-install; keep engine self-update enabled and config/state/API unchanged.
- Add/verify robust port readiness and graceful stop for a no-console child on Windows.
- Engine tests for the mode and shutdown; confirm CLI tests unchanged.

### Phase 2 — Tauri shell MVP (5–8 days)

- Create `desktop/` crate, splash/boot-error page, supervisor (attach-or-spawn, port discovery, logs, retry, quit policy), navigation guard, single-instance, window state, menus/tray basics, external link handling.
- Dev workflow attaching to a running engine; sidecar staging script; local unsigned builds on all three platforms.
- Exit criterion: daily-driver app on all three platforms with full search/title/play/download/pairing flows via existing UI.

### Phase 3 — Packaging, signing, updater, CI (5–8 days)

- Bundle metadata/icons; macOS signed/notarized DMG + updater; Windows signed NSIS + WebView2 bootstrap; Linux deb/rpm/AppImage with dependency metadata and tray support check.
- Integrate into release workflow, version sync check, draft asset handling, updater manifest, signing secrets; PR compile/test jobs.
- Login autostart, tray polish, update prompts/relaunch, docs/README.

### Phase 4 — Hardening and release (3–5 days)

- Clean-machine testing, platform codec fixes/fallbacks, crash/recovery cases, security review of capabilities/navigation, accessibility/keyboard/fullscreen verification, performance measurements.
- Release candidate tag through full pipeline; verify draft assets and installers; publish desktop app alongside CLI.

Total estimate: ~3–4 focused weeks, with Linux codec work as the main variable.

## 11. Decisions and recommended defaults

| Question | Recommendation |
|---|---|
| Which engine to bundle? | Blood engine binary from `pkg/` (current release line), same artifact as CLI. |
| Shared or separate state? | Shared per-user paths with CLI/TUI. Attach to an already-running engine rather than spawning a second one. |
| Engine lifecycle on window close? | Hide to tray and keep engine running (downloads + phone/TV availability); explicit Quit stops app-owned engine gracefully. External/CLI engine is never stopped by the app. |
| Start at login? | Opt-in via Tauri autostart (hidden to tray); never auto-install the engine login service in desktop mode. |
| Engine updates? | Keep engine self-update enabled; the shell restarts or reattaches after the engine exits 75. Tauri updater continues to update the desktop shell. |
| Linux baseline? | Confirm after spike; likely Ubuntu 22.04+/24.04 + Fedora x86_64 with declared GStreamer/WebKitGTK dependencies; AppImage best-effort; no snap/flatpak in v1 (Flatpak sandbox would need portals and is a larger project). |
| Intel Mac / Linux arm64? | Not in v1 unless engine release matrix adds those artifacts; architecture of shell is ready to include them. |
| Windows installer? | NSIS per-user x64 as primary (updater-compatible); MSI optional later. |
| Remote Tauri IPC? | None. Keep webview remote page unprivileged; native actions only via Rust menus/OS events. |
| `.torrent` file association / deep links? | Defer until after v1; architecture supports it via engine API/routes. |

## 12. Acceptance criteria

- On macOS 14+ (Apple silicon), Windows 10/11 x64, and supported Linux x64:
  - Installing and launching the app starts or attaches to the engine and shows the existing Torrential web UI without a second UI codebase.
  - Search, titles, playback (streaming, seeking, audio/subtitles), downloads, queue, device pairing, and TV casting all work through the existing engine and API.
  - Settings, downloads, watch history, and paired devices are shared with the CLI/TUI.
  - Closing the window keeps the app reachable from tray; Quit stops an app-owned engine cleanly; an existing external engine is left running.
  - App bundles are signed (macOS notarized/stapled, Windows Authenticode), pass clean-machine install, and update via Tauri updater with the bundled engine updated in lockstep.
  - Engine self-update stays enabled and the shell restarts or reattaches after an exit 75; login service auto-install does not run in desktop mode.
  - The desktop webview has no Tauri IPC capability and can navigate only to the loopback engine origin; external links open in the system browser.
  - Release pipeline still produces all existing CLI archives, checksums, Docker image, and install scripts unchanged.
  - `DESIGN.md` remains the visual contract; desktop shell's splash/error screen uses the same palette/type tokens and no new UI styles are introduced.

## 13. Open items to settle before coding starts

1. **Linux baseline and playback acceptance:** after the Phase 0 spike, decide exact distro versions and whether the external-player fallback is acceptable for unsupported codecs.
2. **Signing infrastructure:** Apple Developer ID + notarization credentials, Windows code-signing certificate, updater minisign key ownership and secret storage.
3. **Product behavior for existing CLI engine service:** if a user with the CLI login service opens the desktop app, should the app offer to migrate them to desktop-managed background/tray mode, or simply attach and coexist? Recommended: attach + explain; migration opt-in later.
4. **Tray default vs quit-on-close preference:** recommended hide-to-tray with a first-run explanation and a toggle later; confirm with design.
5. **App identity strings:** final bundle identifier (`dev.torrential.desktop`), app display name, tray icon asset, and update endpoint URL.
