# AMAX (LIFE OS V3) native Android

This is the native Kotlin / Jetpack Compose app. It installs beside the current hybrid LIFE OS app and does not replace it.

## Identity

- Package: `life.os.mobile.v3`
- Current source version: `3.3.0`
- Current versionCode: `15`
- Navigation: Today, Money, and JARVIS in the bottom bar. Work, Planning, and Growth are in the side menu.
- Text size follows Android's font and display settings.
- Days off earn a normal day's pay. Only unpaid leave is deducted.
- Light, Dark, and System themes with optional translucent glass cards and blur behind the floating bottom bar (Android 12+)
- JARVIS is a disconnected or preview interface. It does not call a model and does not claim access to LIFE OS records as AI.

## Build

```bash
cd android-v3
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. The side-by-side download copy is `releases/LIFE-OS-V3-debug.apk`.

## Screenshots

```bash
./gradlew testDebugUnitTest --tests '*Capture*' -Pscreenshots=/tmp/shots -Proutes=today,money,today@empty
```

## Install beside the current app

1. Keep the current LIFE OS app installed.
2. Install the V3 debug APK.
3. Finish onboarding.
4. To bring records, export a JSON backup from the current app and import it in V3 under Settings → Backup & import.
5. Compare the counts shown after import, then force-stop V3 and reopen it.

The backup does not contain the active timer, the unsynced outbox, or V2 device settings such as places and protection. Those stay in the current app.

Protection can block Instagram Reels and YouTube Shorts after you allow accessibility access. It has only been tested with Robolectric.

Cloud sync, website filtering, Snapchat blocking, place alerts, and the V2 lock-screen timer are unavailable in this build. Nothing is uploaded.
