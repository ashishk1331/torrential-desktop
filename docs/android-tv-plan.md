# Torrential for Android TV — Implementation Plan

Status: proposed · Target: Android TV / Google TV · Client-only thin wrapper · Plan only

## 1. Summary

Ship Torrential on Android TV as a thin client for a Torrential engine running on another machine. The TV app does not bundle the Blood engine and does not fork the web UI. It is a small native Android app that loads the engine-served web UI in a full-screen `WebView`, with a remote-friendly native setup screen, D-pad/Back handling, and a single-origin navigation guard.

The existing web UI already contains the TV experience:

- `web/src/lib/tv.ts` detects TV browsers (including Android TV and Google TV user agents) and `?tv=on` forces TV mode.
- `web/src/lib/remote.ts` implements spatial arrow-key focus movement, Enter selection, Back handling, and focus recovery.
- `data-tv` scales `rem` with viewport width, uses thick `ink` focus outlines, and scales focused cards.
- The engine already serves the web UI, pairing page, device cookie flow, playback streaming, subtitles, and codec probing.

The Android TV app adds only the native container that a TV browser cannot provide: a launcher icon/banner, first-run server setup, a persistent WebView, remote key bridging, and app lifecycle handling.

## 2. Facts from the current codebase that shape the design

1. **The engine is the host; the TV is a paired client.** The engine's `devices` state binds to the LAN only while a pairing offer is open, a device is paired, a cast grant exists, or the engine runs as a server (`pkg/daemon/devices.blood`). A TV cannot reach the engine until the user starts **Devices → Add a device** on the computer. The offer address is shown on that page, and the 6-digit code is valid for 10 minutes (`web/src/wire.ts`, `PAIRING_MINUTES = 10`).
2. **Pairing is cookie-based and already TV-friendly.** The engine serves `/pair` to strangers on the LAN. The page uses `XMLHttpRequest` (not `fetch`) for broad TV-browser compatibility; `POST /api/pair` sets an `HttpOnly; SameSite=Strict` cookie that lasts 34,560,000 seconds (400 days). `WebView`'s persistent cookie store can hold this cookie across launches.
3. **The web UI has a real TV mode.** `?tv=on` is persisted in `localStorage`, `looksLikeTv` matches Android TV/Google TV user agents, and `useRemote` handles arrow keys, Enter, Back/Escape, and Tizen/webOS Back key codes. On Android TV, the wrapper should load `/?tv=on` on first load so TV mode is deterministic regardless of WebView user agent or touch reporting.
4. **Playback capability is probed in the web UI.** `web/src/player/plan.ts` measures screen size and codec decoding (`h264`, `hevc`, `av1`) via `MediaSource.isTypeSupported` and `navigator.mediaCapabilities`, then sends that to the engine with source requests. The player chooses direct file playback or fragmented MP4 remux/transcode, with H.264/AAC as the compatible fallback.
5. **The engine origin must be used as-is.** The engine's CSRF/Host checks and CSP (`connect-src 'self'`, `script-src 'self' 'wasm-unsafe-eval'`) assume the page is served by the engine. The wrapper must load `http://<host>:<port>/` or `https://<host>[:port]/` directly, not a local `file://` or `tauri://` page with cross-origin API calls.
6. **There is no mDNS/DNS-SD advertisement from the engine today.** The engine knows its `.local` hostname and LAN/tailnet addresses (`pkg/daemon/names.blood`), and the Devices page shows the address to enter, but discovery is manual in v1. Optional mDNS advertising would be an engine change, not an Android TV requirement.
7. **There is no app icon or banner in the repository today.** `pkg/web/icon.blood` contains Heroicons paths, and the web pages use a blank `data:` favicon. A dedicated Torrential TV mark and Android TV banner are new assets.

## 3. Architecture

```
┌──────────────────────── Android TV app (Kotlin) ──────────────────────────┐
│  native setup / connect / error screens (DESIGN.md palette)                │
│  single Activity · immersive landscape · D-pad / Back / media keys         │
│                                                                           │
│  ┌─────────────────────────────────────────────────────────────────────┐  │
│  │ persistent WebView                                                  │  │
│  │  load: http://<engine-host>:<port>/?tv=on                           │  │
│  │  serves: existing Torrential HTML/CSS/JS/WASM from the engine       │  │
│  │  stores: engine cookie + localStorage TV preference                 │  │
│  └───────────────────────────────┬─────────────────────────────────────┘  │
└──────────────────────────────────┼────────────────────────────────────────┘
                                   │ LAN HTTP or HTTPS
                         ┌─────────▼──────────┐
                         │ Torrential engine  │
                         │ on computer/host   │
                         │ paired device      │
                         └────────────────────┘
```

### Why this shape

- **No engine on the TV.** The engine is a Blood binary with platform-specific networking and release artifacts. Android TV devices are low-power, varied in ABI, and not part of the engine release matrix; the TV is a viewer, like a phone browser.
- **No UI fork.** The engine-served web UI is the same UI as desktop/phone/TV browser. UI updates ship with the engine; the TV app only needs to update when shell behavior or Android requirements change.
- **Reuses pairing, streaming, and codec selection.** The TV pairs as a normal device; playback uses the same titles, sources, subtitle, and player pipelines.
- **Minimal native surface.** Native code handles only setup, WebView hosting, navigation limits, lifecycle, and remote keys. No Tauri, no React Native, no second media player in v1.

### Non-goals for v1

- Running the engine on the TV.
- Chromecast/DIAL/Google Cast receiver behavior (casting from a phone to this TV stays out of scope; the app is a paired client).
- A native Kotlin UI for browsing or playback.
- Offline playback.
- Account systems or cloud sync.

## 4. Android TV shell design

### 4.1 Suggested layout

```
android-tv/
  settings.gradle.kts
  build.gradle.kts
  gradle.properties
  app/
    build.gradle.kts
    src/main/
      AndroidManifest.xml
      java/dev/torrential/tv/
        MainActivity.kt          # WebView host, D-pad/Back/media keys, lifecycle
        SetupScreen.kt           # native address entry, error/retry states
        Connection.kt            # URL parsing/normalization, preferences
        NavigationGuard.kt       # WebViewClient origin restriction + error handling
      res/
        layout/                  # setup/error layout (simple Views)
        values/                  # colors from DESIGN.md, strings, themes
        drawable/                # TV banner, launcher/app icons, placeholder
      assets/                    # none required; UI comes from the engine
  README.md                      # build, sideload, emulator, test checklist
```

- Kotlin, minimal dependencies: AndroidX Activity/WebKit (for back handling and optional WebView version checks), Material not required. A single Activity with a programmatic or simple XML layout keeps the APK small.
- `applicationId` / namespace: `dev.torrential.tv` (parallel to the desktop identifier `dev.torrential.desktop`).
- Recommended SDK baseline to confirm in the spike: `minSdk 28` (Android 9), `compileSdk`/`targetSdk` at the current Google Play requirement (35+ at planning time). Android TV devices running older Android may have outdated WebView builds; they should be unsupported unless WebView is updatable.
- TV manifest requirements:
  - `<uses-feature android:name="android.software.leanback" android:required="true" />`
  - `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />`
  - `<uses-feature android:name="android.hardware.gamepad" android:required="false" />`
  - `LEANBACK_LAUNCHER` category on the main Activity, `android:banner` (320×180 TV banner), landscape orientation, no touchscreen requirement.
  - `android:usesCleartextTraffic="true"` or an equivalent network security config for LAN HTTP; restrict loading to the configured engine origin in the WebView client.
  - Do not require phone-only features (telephony, camera, location, touch).
- Android TV app icon: use the warm palette from `DESIGN.md` (`paper #14120f`, `raised #1d1a16`, `ink #f0e9dc`, `action #a6c79a`), plus a dedicated vector mark. Generate adaptive launcher icons and the TV banner from the same mark.

### 4.2 Setup and connection flow

1. **First run:** show a native setup screen with a single input for the engine address and a short instruction:
   - “On the computer running Torrential, open Devices → Add a device. Enter the address shown there.”
   - Accept `host`, `host:port`, `http://host[:port]`, `https://host[:port]`, and full addresses such as the one shown on the Devices page. Normalize to an origin:
     - default scheme `http`;
     - default HTTP port `47919`;
     - HTTPS without a port uses `443`;
     - drop path/query/fragment (`/pair#code` is not needed for manual entry).
   - Support IPv4, hostnames, `.local` names where the TV resolves mDNS, and tailnet names/addresses when the user is on the same tailnet.
   - Save the normalized origin in app preferences; show the address for confirmation before loading.
2. **Pairing:**
   - Load `http://<host>:<port>/?tv=on` (or the HTTPS equivalent).
   - If the engine has an open pairing offer, it redirects to `/pair`; the user enters the 6-digit code from the computer using the TV remote/keyboard.
   - On success, the engine sets the paired-device cookie and redirects to `/`; the app persists the cookie and loads the existing UI.
   - If the user has not started **Add a device** yet, the engine is not listening on the LAN; show a native connection-error screen with clear steps and **Retry** rather than a blank WebView.
3. **Later runs:** load the saved origin directly with `/?tv=on` until pairing preference is established; the engine redirects to `/pair` if the cookie is missing/expired/revoked, and the web app redirects there after a 401.
4. **Change server:** provide a native route reachable from the setup/error screen and from the TV remote Menu key (or a small native “Server” action) to clear the saved origin/cookies and return to setup. Clearing app data also resets it.
5. **Pairing input fallback:** the engine's `/pair` page already uses a numeric input and `XMLHttpRequest`. Verify that the Android TV WebView brings up a usable on-screen keyboard with the D-pad. If not, add a native pairing screen that submits `POST /api/pair` with JSON `{"code":"..."}` to the configured origin, stores the returned `Set-Cookie` token through `CookieManager`, and then loads the engine UI. This fallback still uses the existing pairing API; it must not bypass pairing.

### 4.3 WebView and remote integration

- **TV mode:** append `?tv=on` to the first URL; the web UI persists this in `localStorage`. This guarantees large TV scaling and spatial remote navigation even if the WebView reports touch capability or an unusual user agent.
- **Remote keys:**
  - Android TV D-pad keys map to the DOM `ArrowUp`/`ArrowDown`/`ArrowLeft`/`ArrowRight` events used by `web/src/lib/remote.ts`; Enter selects. Ensure the WebView has focus and does not consume keys in native chrome.
  - Back: intercept Activity back navigation and dispatch an `Escape` `keydown` event to the page so the web UI closes overlays/players or navigates back using its existing remote logic. If the page is at the root and consumes nothing, exit the app. Use a one-way key event dispatch (or `evaluateJavascript`), not a general JavaScript bridge.
  - Media keys: verify Play/Pause/Fast-Forward/Rewind from the TV remote; map them to the player's existing controls/keyboard shortcuts if the WebView does not do so natively. Do not add a second playback control layer.
  - Long-press/context: avoid interfering with the remote's normal behavior; no touch gestures are required.
- **WebView settings:**
  - JavaScript enabled, DOM storage enabled, database/storage path default, cookies enabled and third-party cookies disabled.
  - `WebView.setBackgroundColor("#14120f")` and the window background set to `paper` to avoid a white flash during startup.
  - Hardware acceleration enabled (default); zoom controls disabled; no overscroll glow; no mixed-content relaxation beyond the configured engine origin.
  - `mediaPlaybackRequiresUserGesture` left enabled; playback starts from a remote Enter press.
  - Debug-only `WebView.setWebContentsDebuggingEnabled(true)`; never in release builds.
  - Bundle WebView version check (e.g. `androidx.webkit`) and show an “Update Android System WebView” screen if the TV's WebView is below the tested Chromium baseline or lacks `MediaSource` H.264/AAC support. Confirm the exact baseline during the spike.
- **Fullscreen and screen:**
  - Landscape, immersive sticky mode hiding system bars; keep the screen on while the app is in the foreground (`FLAG_KEEP_SCREEN_ON`), so the TV screensaver does not interrupt playback. Revisit for paused state if needed.
  - Implement `WebChromeClient.onShowCustomView` / `onHideCustomView` for HTML5 video fullscreen requests; verify the existing player's full-screen path on Android TV.
  - Respect overscan: test on a TV with 5% overscan; the existing centered page column and player edge variables should already stay clear, but verify focus rings and bottom controls.
- **Navigation guard:**
  - `WebViewClient.shouldOverrideUrlLoading` allows only the configured engine origin (same scheme, host, and port, including paths and queries).
  - External `http(s)` links (for example GitHub links in update notices) are blocked in the TV shell with a native toast/screen saying to open them on a phone or computer; non-HTTP schemes are blocked unless explicitly supported later.
  - Disable `file://` and `content://` access from the page; never call `addJavascriptInterface`.
  - Handle `onReceivedError`, `onReceivedHttpError`, `onRenderProcessGone`, and SSL errors with native error/retry/recreate states; never silently continue on a certificate error.
- **Cookie and storage lifecycle:**
  - Accept cookies for the configured origin, flush the cookie store when the app pauses/after pairing, and keep storage persistent across reboots/launches.
  - Do not clear cookies/state on normal close. Clear them only through **Change server** or Android's app-data clear.
  - If the TV's IP or the engine's address changes, the saved origin no longer resolves; show the native connection error and offer **Change server** rather than an unrecoverable WebView error page.
- **Native design:**
  - Setup/error screens use the palette and type tokens from `DESIGN.md`. They should be simple, quiet, and remote-focusable: one primary `action` button, readable `ink` text on `paper`, `raised` inputs, `error` text for failures. Do not introduce a separate visual language for the native shell.

### 4.4 Engine changes

**v1 requires no engine changes.** The existing engine already provides:

- LAN exposure while a pairing offer/device exists;
- `/pair` and `POST /api/pair` with the persistent cookie;
- the embedded web UI with `?tv=on`, spatial remote navigation, and TV scaling;
- playback/codec probing and H.264 remux fallback;
- all API routes used by the web UI.

Optional follow-ups, only if the spike shows they are needed:

1. **mDNS/DNS-SD advertisement** (`_torrential._tcp`) so the TV app can discover engines on the LAN. This would be a Blood engine feature and would need cross-platform tests; manual address entry remains the fallback.
2. **Native pairing entry point or short deep link** if WebView text input on Android TV proves unreliable. Keep the existing pairing contract unchanged.
3. **TV-specific playback preference** only if the web UI's existing capability probe does not select a compatible stream on a real device.

## 5. Playback and codec considerations

Android TV WebView is Chromium-based, but the installed WebView version and device hardware vary. The wrapper must not assume all codecs work.

- **H.264/AAC is the compatibility baseline.** The engine can remux to fragmented MP4 and transcode video to H.264 when the chosen stream is unsupported; the web player already probes `MediaSource.isTypeSupported` before choosing a plan.
- **HEVC/AV1 depend on the TV and WebView.** Let the existing `navigator.mediaCapabilities` probe rank sources; verify on real devices that HEVC is only chosen when hardware/software decoding is reported supported. If WebView under-reports capabilities, prefer H.264 via the existing player preference path rather than adding a TV-only player.
- **Audio:** test AAC stereo and surround audio. WebView cannot generally do HDMI passthrough; the engine's existing offered audio streams/remux/transcode path must supply a playable track. Verify audio track switching and sync.
- **Subtitles:** test embedded and external WebVTT subtitles, subtitle timing/offset, and subtitle rendering over bright video (the existing `text-outlined` style).
- **Streaming behavior:** test direct Range playback, MSE remux playback, seeking while downloading, buffering indicators, and recovery when the engine is unreachable.
- **Performance:** measure startup to first focusable screen, time to first playable frame, memory/CPU during 1080p playback, and seek responsiveness on a low-end Android TV device. The TV only runs the WebView, not the engine, so heavy networking remains on the host.

## 6. Security and privacy

- **Trust boundary:** the paired engine and its cookie are the only authority. The TV app stores only the engine origin and WebView state; it has no accounts, telemetry, ads, or cloud services.
- **Origin restriction:** only the configured engine origin is loaded. External navigation is blocked; no JavaScript bridge or file/content access is exposed to the remote page.
- **Transport:** LAN HTTP is supported for the same pairing model as phones and TVs (`127.0.0.1` is not reachable from the TV, so the engine is reached by its LAN/tailnet address). HTTPS is supported for a reverse proxy or tailnet endpoint. Warn in the README that pairing and viewing over untrusted networks should use HTTPS or a private VPN; never disable certificate validation.
- **Cleartext policy:** Android's cleartext allowance is required for LAN HTTP; because the navigation guard restricts the WebView to the configured origin, the app should not become a general cleartext browser.
- **Cookies:** the engine cookie is `HttpOnly`, `SameSite=Strict`, and stored in the app's private WebView storage. Do not log cookies or inject them into URLs.
- **Removal:** removing the device on the computer invalidates access; the TV app receives 401/redirects to `/pair` and must require a new code.
- **Release hygiene:** signed release builds only, obfuscation/minification optional but verify WebView/JS behavior, no debug WebView, no exported unnecessary components, and a privacy policy noting local-network communication and no data collection.

## 7. Packaging, build, and release

- **Build:** Gradle project under `android-tv/`; produce a debug APK for sideloading and a signed Android App Bundle (`.aab`) for Google Play.
- **Local development:**
  - Android Studio with an Android TV emulator image (1080p) and a real Google TV/Android TV device; use `adb connect <tv-ip>` for wireless debugging.
  - Run a Torrential engine on the development machine, open **Devices → Add a device** on the computer, then point the TV app at the computer's LAN address.
  - For emulator-to-host access, use the host's LAN address (or emulator port forwarding for development only); do not embed `10.0.2.2` in production.
- **CI:**
  - Add a workflow job that builds the debug APK and runs Gradle unit/lint checks on pull requests touching `android-tv/**`.
  - On release tags, build a signed release AAB if signing secrets are configured; uploading to Play can be manual first or automated with a Play service account. Signing credentials stay in GitHub Actions secrets; forks build unsigned debug artifacts.
  - Versioning is independent from the engine (`0.1.0` for the TV shell). The web UI and engine compatibility travel with the engine; optionally show a minimum-engine compatibility notice during setup if the engine is too old.
- **Play Store requirements (Android TV):**
  - TV banner (320×180), TV screenshots (16:9), feature graphic, app description, content rating questionnaire, privacy policy, data safety form.
  - Verify Play Console declares TV form factor and that the app installs/launches with a D-pad-only remote on a clean TV profile.
  - Provide a sideload APK path in the README for development and private testing.
- **Updates:** the shell updates through Google Play (or sideload APK for development). The web UI updates automatically with the paired engine; the shell does not need an updater service or background installer.

## 8. Testing strategy

- **Unit tests (Kotlin/JVM):** URL normalization (host, port defaults, HTTPS, paths stripped, IPv6 if supported), saved-origin validation, navigation allowlist, error-state mapping, `?tv=on` URL construction.
- **Instrumented/emulator tests:** launch setup screen, enter origin, load a mock engine page, verify origin guard and external-link blocking, Back behavior, WebView recreation after renderer crash, cookie persistence across process restart.
- **Real-device matrix:** at least one Google TV device, one Android TV device, and one low-end/older Android TV device if supported; check WebView version, D-pad focus, on-screen keyboard, pairing code entry, playback, subtitles, seeking, audio, fullscreen, screen-on behavior, sleep/wake, and network loss/recovery.
- **Integration with the real engine:**
  - Start engine on macOS/Linux/Windows; open **Devices → Add a device**; confirm engine listens on LAN.
  - Pair TV by entering the displayed address and 6-digit code; verify device appears in the paired list with its TV/WebView-derived name.
  - Browse home/search/title, play a real torrent, seek, switch audio/subtitles, pause/resume/remove download (where allowed), verify watch position and library state are shared with desktop/phone.
  - Remove the device on the computer; verify the TV returns to pairing and cannot reach API routes.
  - Restart TV/app and engine; verify cookie/origin persistence and reconnect.
  - Test the engine loopback-only case (no pairing offer) to confirm the native “open Add a device on the computer” error.
- **Manual acceptance checklist per release:** clean install, first-run setup, pairing, 1080p playback of H.264/AAC, HEVC behavior, subtitle rendering, D-pad navigation on all pages, Back from player/overlay/home, media keys, overscan, Wi-Fi drop/recovery, engine update compatibility, remove/re-pair.

## 9. Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| WebView text input / on-screen keyboard is awkward or broken with D-pad | Cannot enter engine address or pairing code | Native address setup screen; spike pairing page input; fallback native pairing form using existing `/api/pair` and `CookieManager` |
| Old or non-updatable WebView on cheap Android TV devices | WASM/MSE/JS features missing; blank or broken UI | Check WebView version and required APIs at startup; show update/unsupported screen; test minimum device baseline; document supported Android TV versions |
| Codec/audio differences across TV chipsets | Playback fails or audio is unsupported | Rely on existing viewer codec probe and H.264/AAC remux fallback; test H.264/AAC, HEVC, surround audio on real devices; keep web UI as the single player |
| Engine not reachable because it is loopback-only until pairing starts | First-run confusion / timeout | Native error screen explains **Devices → Add a device** on the computer and offers Retry; document exact steps |
| Engine address changes (DHCP, hostname) | Saved origin stops working | Show native error with **Change server**; recommend `.local`/tailnet stable names or static reservation; optional mDNS discovery later |
| Android TV Back/media key mapping differs from TV browsers | Remote back exits app or player controls do not respond | Explicit Activity key handling; dispatch DOM Escape/arrow events; test across remotes; keep player keyboard behavior unchanged |
| Fullscreen video uses WebChromeClient custom view | Video appears wrong or controls lost | Implement `onShowCustomView`/`onHideCustomView`; verify existing player fullscreen path; fall back to CSS/in-page full screen if necessary |
| Cleartext HTTP on LAN or untrusted network | Pairing cookie exposed on shared networks | LAN-only default instructions; HTTPS/tailnet support; no certificate bypass; origin guard; no third-party content |
| Play Store TV policy/review delays | Release blocked | Start Play Console TV setup early; prepare banner/screenshots/privacy/data-safety; keep sideload build available for testing |
| No brand icon asset | Launcher/banner looks generic | Design the TV mark and banner from the `DESIGN.md` palette before Play submission |

## 10. Phased milestones

### Phase 0 — Capability spike (2–3 days)

- Build a throwaway WebView wrapper and sideload it on an Android TV emulator and at least one real Google TV/Android TV device.
- Verify: load real engine UI with `?tv=on`, LAN reachability/pairing page, D-pad focus/navigation, Enter/Back mapping, on-screen keyboard in `/pair`, cookie persistence, H.264/AAC playback via MSE, fullscreen, subtitles, seeking, screen-on behavior, and overscan.
- Record WebView versions, codec support, and any required Android permissions/cleartext settings in `android-tv/README.md`.
- Decision gate: confirm WebView meets playback requirements; if not, evaluate whether a later Media3/ExoPlayer shell using the engine's stream API is warranted (out of scope for v1).

### Phase 1 — Android TV shell MVP (3–5 days)

- Create `android-tv/` Gradle project, manifest/TV features, app icon/banner, setup screen, origin persistence, WebView host, navigation guard, error/retry states, Back/D-pad handling, cookie persistence, and debug build instructions.
- Pair with a real engine through `/pair`; verify normal browsing and playback routes load.
- Exit criterion: installable debug APK on a TV/emulator; user can enter engine address, pair, browse, play a video, and reconnect after restart.

### Phase 2 — Playback and platform hardening (3–5 days)

- Validate codec matrix and audio/subtitle behavior on real devices; adjust only via existing player/engine mechanisms if needed.
- Implement fullscreen custom-view handling, renderer-crash recovery, WebView version checks, media keys, screen-on/immersive polish, overscan checks, and change-server flow.
- Test engine remove/re-pair, engine offline/online, Wi-Fi drop/recovery, and low-end device performance.
- Exit criterion: full manual matrix passes on supported devices; no UI fork or engine changes required.

### Phase 3 — Release (2–3 days)

- Sign release builds; add CI debug build/lint and optional signed release workflow; document signing secrets and Play upload.
- Prepare Play Console TV listing assets, privacy policy/data safety, and supported-device notes; run a closed test track before publishing.
- Exit criterion: signed AAB installs from Play on a clean TV profile, pairs, plays, and updates through the shell with the existing engine UI.

Total estimate: ~2–3 focused weeks, excluding Play review time and real-device availability.

## 11. Decisions and recommended defaults

| Question | Recommendation |
|---|---|
| Platform scope | Android TV / Google TV first; Tizen/webOS web apps are separate projects and can reuse the same web UI later. |
| App role | Paired client only; never bundles or runs the engine. |
| UI implementation | Full-screen WebView loading the engine-served UI with `?tv=on`; reload `/?tv=on` from the shell. |
| Native shell | Kotlin, single Activity, minimal AndroidX dependencies, XML/programmatic setup UI. |
| Minimum Android version | Start with `minSdk 28` (Android 9) and confirm against WebView/MSE support during the Phase 0 spike. |
| Connection method | Manual engine address from **Devices → Add a device**, persisted per app; optional mDNS discovery later. |
| Pairing | Existing `/pair` page and cookie flow; native pairing fallback only if WebView IME fails the spike. |
| Back/media keys | Activity Back dispatches page Escape; media keys map to existing player controls if not native. |
| State | Only server origin in preferences and persistent WebView cookies/storage; no accounts or analytics. |
| Playback | Existing web player and codec probe; no embedded ExoPlayer/Media3 in v1. |
| Distribution | Google Play AAB for releases; debug APK sideload for development. |
| Versioning | Independent TV shell version; UI ships with the engine. |
| Casting | Not a cast receiver in v1; casting from phone to the TV uses the engine's existing TV/cast flow only where the TV exposes a compatible receiver. |

## 12. Acceptance criteria

- On a supported Android TV / Google TV device with a remote:

  - Installing and launching the app shows a remote-friendly setup screen, accepts an engine address, and persists it.
  - With **Devices → Add a device** open on the computer, the TV loads `/pair`, enters the displayed code, pairs successfully, and opens the existing Torrential web UI in TV mode.
  - The app loads only the configured engine origin; external links and non-allowlisted origins are blocked; no JavaScript bridge is exposed to the page.
  - D-pad focus moves spatially, Enter activates, and Back correctly closes overlays/players or navigates back using the existing TV remote behavior.
  - Browsing, search, titles, playback, seeking, audio/subtitle selection, and watch-position/library synchronization work through the existing engine and web UI.
  - Video playback works for at least H.264/AAC on all supported devices, with HEVC/AV1 behavior matching the TV/WebView capability probe; chrome does not reveal overscan/white-flash issues.
  - The TV remains paired across app restarts and engine restarts while the cookie is valid; removing the device on the computer forces re-pairing.
  - The app clears its saved origin/cookies via **Change server**/clear-data; no debug WebView or telemetry is present in release builds.
  - A signed release AAB can be built, installed from a Play closed test track on a clean TV profile, and updated without bundling the engine.

## 13. Open items to settle before coding starts

1. **Supported Android TV baseline:** confirm `minSdk`, minimum WebView/Chromium version, and whether Google TV-only or broad Android TV support is required.
2. **First-run connection UX:** confirm manual address entry is enough for v1; decide whether to add engine mDNS advertising in a later engine PR.
3. **Pairing input method:** verify on-screen keyboard entry in `/pair` on target devices; decide whether the native pairing fallback ships in v1.
4. **Playback acceptance bar:** settle which codecs/audio formats must play natively on the TV WebView and whether an unsupported-codec message is acceptable.
5. **Distribution:** Google Play public listing versus private/sideload distribution; Play Console account, signing key ownership, privacy policy, and TV banner/screenshots.
6. **Change-server UX:** choose the remote shortcut/button for opening server settings without adding a visible toolbar to the engine UI.
