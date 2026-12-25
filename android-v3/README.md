# LIFE OS V3 native Android

This is the native Kotlin / Jetpack Compose rebuild. It sits beside the current hybrid `android/` app and does not replace it.

## Identity

- Namespace: `life.os.mobile`
- Development applicationId: `life.os.mobile.v3`
- The current installed app (`life.os.mobile` or `life.os.mobile.preview`) is left unchanged so V3 can be installed beside it.

## What this build includes

- Native shell with Today, Money, JARVIS, left drawer, and an animated plus that opens a right-side panel
- Chromium-style surfaces, larger corners, and themes including Iron Man and gradient looks
- Room database covering the existing Dexie tables
- Local flows for tasks, habits, journal, money, work days, focus timer, learning, goals, projects, and coding
- JSON backup import and export
- Local JARVIS answers from on-device data
- A Today home-screen widget

## Not finished yet

- In-place Dexie/IndexedDB migration from the WebView origin
- Supabase auth and cloud sync
- Full native ports of every V2 screen
- Existing Java protection, lock-screen timers, and place services
- Cloud JARVIS

## Build

Requires JDK 17, Android SDK 35, and Gradle 8.10.2.

```powershell
cd android-v3
.\gradlew.bat assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/` and can be copied to `out/LIFE-OS-V3-debug.apk`.

## Install beside the current app

1. Copy `android-v3/out/LIFE-OS-V3-debug.apk` to the phone.
2. Allow installs from that file source if Android asks.
3. Install **LIFE OS V3**. The existing LIFE OS icon should stay installed.
4. Open LIFE OS V3, finish onboarding, tap plus, and confirm the side panel.
5. To bring old data: export a JSON backup from the current app, then import it in V3 Settings.
