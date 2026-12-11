# LIFE OS for Android

This personal-install build bundles the web app for offline use. It needs Android 8 or newer and a current Android System WebView. It uses a separate app data directory. To bring cloud records across, sync the web app first, then connect the same Supabase project and account in the Android app. For local-only data, use Settings → Data Backups to export and restore a backup on a fresh install.

Open More → Study Timer and enable phone timer alerts. On Android 13 and later, allow notifications. On Android 12 and later, allow precise alarms if prompted for on-time focus and break alerts. Android's notification, lock-screen, and Do Not Disturb settings govern sound and visibility. Stopwatch notifications count up. Pomodoro notifications count down and offer a next-phase action at completion. Pausing, resetting, and finishing update the phone alarm. Opening a completion action returns to the timer and begins the next phase.

## Build

Install project dependencies with `npm ci`. Use a JDK (17 or newer), the Android SDK platform 35, build-tools 35.0.0, Bash and zip. Set `ANDROID_HOME`, `LIFEOS_KEYSTORE`, and `LIFEOS_STORE_PASS` and run `android/build-apk.sh`. The script builds the Android assets and writes a verified signed APK to `android/out/LIFE-OS.apk`. Use a private signing keystore with the alias `lifeos`; retain it for future updates to an installed copy. Increase the manifest version code for each release. To build the web deployment, run the usual `npm run build`.
