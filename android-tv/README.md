# Torrential for Android TV

A thin native Kotlin shell for Android TV and Google TV. It loads the
engine-served Torrential web UI in a full-screen WebView with TV mode forced on,
and adds the pieces a TV browser cannot provide: a Leanback launcher entry, a
remote-friendly setup screen, a single-origin navigation guard, and Android
lifecycle/key handling.

The TV app does **not** run or bundle the Torrential engine. It is a paired
client for an engine on another computer, phone, or server on the same LAN,
tailnet, or HTTPS endpoint.

## Requirements

- JDK 17
- Android SDK with compile/target SDK 36 and build-tools 36
- An Android TV / Google TV emulator or device (Android 9 / API 28 or newer)
- Android System WebView Chromium 100 or newer on the TV (checked at startup)

Build from this directory:

```sh
cd android-tv
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Run on an emulator:

```sh
"$ANDROID_HOME/emulator/emulator" -avd <tv-avd-name>
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p dev.torrential.tv -c android.intent.category.LEANBACK_LAUNCHER 1
```

On a Google TV / Android TV device, enable developer options and network
debugging, then:

```sh
adb connect <tv-ip>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Connect and pair

1. On the computer running Torrential, open **Devices → Add a device**. The
   engine only listens on the LAN while a pairing offer is open, a device is
   paired, a cast grant exists, or the engine is running as a server.
2. Launch the TV app. Enter the address shown on the Devices page. Accepted
   forms include `host`, `host:port`, `http://host:port`,
   `https://host[:port]`, and the full address shown there. The default HTTP
   port is `47919`; HTTPS without a port uses `443`.
3. The app normalizes the address to an origin, loads
   `http://<host>:<port>/?tv=on`, and the engine redirects to `/pair` when
   needed. Enter the 6-digit code from the computer with the TV remote or an
   attached keyboard.
4. On success the engine sets its `HttpOnly` paired-device cookie, which the
   app's persistent cookie store keeps across restarts. The existing Torrential
   UI opens in TV mode with spatial D-pad focus and large TV scaling.

Later launches go straight to the saved origin. If the cookie is missing,
expired, or the device was removed on the computer, the engine redirects back
to `/pair`. If the address moved or the engine is offline, the native error
screen offers **Retry** and **Change server**.

### Change server / unpair

Press the remote **Menu** key while the web UI is open, or choose **Change
server** on an error screen. This clears the saved origin, WebView cookies, and
local web storage before returning to the setup screen. Clearing Android app
data has the same effect.

## What the shell handles

- **Display:** landscape, immersive sticky system bars, screen kept on while in
  the foreground, paper-colored window/WebView background to avoid a white
  flash, and HTML5 video custom-view fullscreen.
- **Remote:** D-pad arrows and Enter go to the WebView and the web app's
  spatial focus logic. Back dispatches a cancelable `Escape` keydown to the page
  first; if the page does not consume it, the WebView history is used, then the
  app exits. Media play/pause, fast-forward, and rewind dispatch Space,
  ArrowRight, and ArrowLeft to the existing player controls.
- **Navigation guard:** only the configured engine origin (same scheme, host,
  and port) is allowed in the WebView. External HTTP(S) links are blocked with
  an on-TV toast telling the user to open them on a phone or computer. File,
  content, JavaScript, data, and other non-HTTP schemes are blocked. No
  JavaScript interface is registered.
- **WebView configuration:** JavaScript and DOM storage enabled; file and
  content access disabled; third-party cookies disabled; mixed content blocked;
  zoom controls, overscroll, and multiple windows disabled; WebView remote
  debugging enabled only in debug builds.
- **Errors:** main-frame network errors, HTTP errors, SSL/certificate errors
  (always cancelled, never bypassed), and renderer crashes show a native
  error/retry screen instead of a blank WebView. Retry recreates the renderer
  after a crash.
- **WebView baseline:** startup checks the installed Android System WebView
  package; below Chromium 100 or when unavailable, a native screen asks the
  user to update Android System WebView.

## Security notes

- Transport defaults to LAN HTTP because that matches the engine's existing
  paired-device model. Use HTTPS (reverse proxy or tailnet HTTPS endpoint) or a
  private VPN when the network is not trusted; the app never disables
  certificate validation.
- The TV stores only the engine origin in private app preferences and its
  cookies/localStorage in the private WebView store. There are no accounts,
  telemetry, ads, or cloud services.
- Pairing and viewing are authorized solely by the engine's paired-device
  cookie. Removing the device on the computer revokes that authority.

## Test checklist

Unit tests (`./gradlew testDebugUnitTest`) cover address normalization (default
ports, HTTPS, paths/fragments stripped, credentials rejected, IPv6 brackets,
invalid input) and the origin allowlist (same-origin paths, host case, port and
scheme mismatches, non-HTTP schemes, blank page).

Manual acceptance per release:

- [ ] Clean install shows the native setup screen; address persists across
      app relaunch.
- [ ] With **Devices → Add a device** open, the TV loads `/pair`, the on-screen
      keyboard works, and a valid code pairs and opens the web UI in TV mode.
- [ ] External links are blocked; only the configured origin loads.
- [ ] D-pad focus moves spatially, Enter activates, Back closes overlays and
      players or exits from the root.
- [ ] H.264/AAC playback works; HEVC/AV1 match the web player's capability
      probe; subtitles, seeking, audio-track switching, and fullscreen work.
- [ ] Screen stays on during playback; sleep/wake and Wi-Fi drop/recovery
      behave.
- [ ] Removing the device in the engine forces re-pairing.
- [ ] **Change server** clears origin and cookies and returns to setup.
- [ ] Engine offline or loopback-only shows the native error with retry and
      change-server actions.
- [ ] No debug WebView, telemetry, or exported extra components in release.

## Release builds

Release signing is optional for local builds and is enabled from environment
variables or an untracked `android-tv/keystore.properties`:

| Environment variable | keystore.properties key |
| --- | --- |
| `TORRENTIAL_TV_KEYSTORE` (path) | `storeFile` |
| `TORRENTIAL_TV_KEYSTORE_PASSWORD` | `storePassword` |
| `TORRENTIAL_TV_KEY_ALIAS` | `keyAlias` |
| `TORRENTIAL_TV_KEY_PASSWORD` | `keyPassword` |

```sh
cd android-tv
./gradlew bundleRelease
```

The signed AAB is written to `app/build/outputs/bundle/release/app-release.aab`.
Signing files and passwords are ignored by git and must never be committed.

CI (`.github/workflows/android-tv.yml`) runs unit tests, lint, and debug APK
assembly for changes under `android-tv/`. Release tags named
`android-tv-v*` trigger `.github/workflows/android-tv-release.yml`, which
decodes `TORRENTIAL_TV_KEYSTORE_BASE64` into a temporary keystore and builds the
signed AAB. Required repository secrets:

- `TORRENTIAL_TV_KEYSTORE_BASE64`
- `TORRENTIAL_TV_KEYSTORE_PASSWORD`
- `TORRENTIAL_TV_KEY_ALIAS`
- `TORRENTIAL_TV_KEY_PASSWORD`

## Play Store TV listing checklist

- 320×180 TV banner (generated from `res/drawable/tv_banner.xml`)
- 16:9 TV screenshots of setup, home, title, and playback
- feature graphic, app description, content rating, privacy policy
  (`docs/android-tv-privacy.md`), and data-safety form
- declare TV form factor and verify install/launch with a D-pad-only remote on
  a clean TV profile before promoting from a closed test track
