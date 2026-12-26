# LIFE OS V3 native Android

This is the native Kotlin / Jetpack Compose rebuild. It sits beside the current hybrid `android/` app and does not replace it.

## Identity

- Namespace: `life.os.mobile`
- Development applicationId: `life.os.mobile.v3`
- The current installed app (`life.os.mobile` or `life.os.mobile.preview`) is left unchanged so V3 can be installed beside it.

## What this build includes

- Native shell with Today, Money, JARVIS, a glass drawer, a floating pill tab bar, and an animated plus that opens a right-side panel
- Chromium glass surfaces, themes including Iron Man, and settings for glass level, reduced motion, and text scale
- Room database covering the existing Dexie tables
- Local screens for planner blocks, calendar, finance subpages, habits, journal, reviews, insights, learning, goals, projects, coding, work, and focus
- JSON backup import and export
- Local JARVIS answers from on-device data
- A Today home-screen widget

## Not finished yet

- Phone QA of `3.0.0-dev.5`
- Voice expense, Dexie migration, cloud sync, and V2 Android services
- Full V2 field parity
- In-place Dexie/IndexedDB migration from the WebView origin
- Supabase auth and cloud sync
- Full V2 parity, including CSV import and voice expense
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
