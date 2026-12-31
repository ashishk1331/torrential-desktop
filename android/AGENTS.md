## Rules

Write code only. Commit to local branches only. Never push, open pull requests, merge or start CI. Never change `vendor/btorrent`, never touch `nexxeln/torrential` or `nexxeln/btorrent`, and never commit `desktop/.env`.

Keep the engine and app changes behind the Android-only paths and environment variables described in `docs/android-plan.md`. Never run a full engine build on this computer; the engine is built in CI.

## Build commands

```sh
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.

Install the Android SDK and NDK on a fresh agent machine with `android/scripts/install-sdk.sh`.
