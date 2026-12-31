# Torrential for Android

The app runs the Torrential engine on the phone and shows its web pages in a
WebView. Films download to the phone and play there. It has four tabs: Search,
Bookmarks, Downloads and Settings.

It needs Android 9 (API 28) or newer, a 64-bit ARM phone, and Android System
WebView 100 or newer.

## What is where

- `app/src/main/java/dev/torrential/app` - the activity, the engine's service,
  and the native screens for downloads and power
- `app/src/main/assets/web` - the web pages, copied from the engine's source by
  `scripts/bundle-web.sh`
- `app/src/main/jniLibs/arm64-v8a` - `libffmpeg.so` and `libffprobe.so`, built
  by `ffmpeg/build.sh`, and the engine as `libtorrential.so`, which is not in git
- `engine/commit` - the engine commit the pages and the engine come from
- `../.maestro` - tests that drive the app on a connected phone

## Build and test

Put the engine in place with `scripts/stage-engine.sh` first. Without it the app
builds, and says that its engine could not start.

```sh
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
bash ../.maestro/run.sh
```

`run.sh` clears the app's data unless `KEEP=1` is set.

## Release

An APK only updates one signed with the same key, so every release must use the
same keystore. Name it in `android/keystore.properties`, which git ignores:

```
storeFile=/path/to/torrential-release.jks
storePassword=...
keyAlias=torrential
keyPassword=...
```

Raise `versionCode` and `versionName` in `app/build.gradle.kts`, then:

```sh
./gradlew assembleRelease
```

Upload the APK to a GitHub release with a tag such as `android-v0.1.0`, and do
not mark it as the latest release: the computer app looks for its updates there.

## Licenses

The APK contains ffmpeg and ffprobe 7.1 with x264, under the GNU GPL. Their
exact sources and options are in `ffmpeg/build.sh`.
