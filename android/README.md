# LIFE OS for Android

This personal-install build bundles the web app for offline use. It needs Android 8 or newer and a current Android System WebView. It uses a separate app data directory. To bring cloud records across, sync the web app first, then connect the same Supabase project and account in the Android app. For local-only data, use Settings → Data Backups to export and restore a backup on a fresh install.

## Lock-Screen Notifications & Reminders

Open **More → Study Timer** and enable **Phone & Lock-Screen Alerts**.
- On Android 13+, allow notifications.
- On Android 12+, allow precise alarms when prompted for on-time focus, break, task, and habit reminders.
- Channels `timer_progress_v2`, `timer_alerts_v2`, and `daily_reminders_v1` use `VISIBILITY_PUBLIC` so running timers, focus/break completions, and today's scheduled task & habit reminders display directly on your Android lock screen (governed by your device's system lock-screen privacy setting: make sure *"Show sensitive content"* / *"Show all notification content"* is allowed on the lock screen in Android Settings if your OEM hides notifications by default).
- Tap **Test Lock-Screen Alert** in Study Timer to verify lock-screen delivery immediately.

## Home Screen Widgets

Long-press an empty space on your Android home screen → **Widgets** → **LIFE OS**:
1. **LIFE OS · To-Do List (`TodoWidgetProvider`)**: Shows today's tasks, remaining count, `+ Add` shortcut, and lets you tap any task directly on your home screen to check/uncheck it (synced into LIFE OS & Supabase on next open).
2. **LIFE OS · Quick Expenses (`ExpenseWidgetProvider`)**: Shows Today's spend, This Month's spend, Budget Left, latest transaction, and 1-tap `+ Food`, `+ Petrol`, `+ Other`, and `+ Expense` shortcuts.

## Build

Install project dependencies with `npm ci`. Use a JDK (17 or newer), the Android SDK platform 35, build-tools 35.0.0, Bash and zip. Set `ANDROID_HOME`, `LIFEOS_KEYSTORE`, and `LIFEOS_STORE_PASS` and run `android/build-apk.sh`. The script builds the Android assets and writes a verified signed APK to `android/out/LIFE-OS.apk`. Use a private signing keystore with the alias `lifeos`; retain it for future updates to an installed copy. Increase the manifest version code for each release. To build the web deployment, run the usual `npm run build`.

## Work and home prompts

In Settings → Work & home alerts, save each place from that location. The work site is part of your private account. Home stays on the device. Work attendance is submitted only after confirmation. Dismiss a departure prompt if you are on a short break. Home displays yesterday’s unfinished planner tasks once a day, excluding shifts, breaks and demo items.

Chrome checks locations while the app is visible. In a direct Android build, select **Enable background alerts** and allow precise location, notification access and background location. Android may require choosing **Allow all the time** under app permissions, then returning to enable alerts. The OS delivers proximity events, which can be delayed or missed by power saving or poor GPS. Task names are kept out of the notification. Test on the device before relying on this for attendance. Disable background alerts to unregister both places.
