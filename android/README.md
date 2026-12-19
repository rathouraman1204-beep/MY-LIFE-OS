# LIFE OS for Android

This personal-install build bundles the web app for offline use. It needs Android 8 or newer and a current Android System WebView. It uses a separate app data directory. To bring cloud records across, sync the web app first, then connect the same Supabase project and account in the Android app. For local-only data, use Settings → Data Backups to export and restore a backup on a fresh install.

## JARVIS on Android

For V2 Preview 4, install 2.1 Preview 1 as an update and open Life OS once. Keep the existing installation and its local data. If Android reports a signature mismatch, check the installed build before doing anything else.

1. Search Android Settings for **Digital assistant app** and select **Life OS V2** or **JARVIS** if listed. On phones set up to launch the assistant with the power button, hold it while unlocked.
2. If your phone filters the list of assistants, edit Quick Settings and add the **JARVIS** tile. The microphone in the JARVIS composer also opens the panel.
3. Select English (India) or Hindi, tap **Speak**, then allow microphone access. Android's speech service may process audio remotely. Typing works without microphone access.
4. Try “Petrol ke 150 rupay add kar de” and tap **Open Jarvis**. Check the amount, category, date and account, then cancel the test or save a real expense. Try “25 minute ka timer lagao” and check the duration before starting.

Opening the panel never starts recording. Life OS ignores caller-supplied text and screen contents. The pending draft is held in memory for up to 90 seconds and can be picked up once. General questions wait in the composer until you send them. **Read aloud** requires an installed offline voice.

## Timer and alerts

Open **Settings** or **Focus → Lock-screen timer & alerts**. Tap **Enable alerts**, allow notifications and, on Android 12 or later, enable precise alarms if offered. Tap **Test alert** to check delivery. Android lock-screen privacy, battery settings and Do Not Disturb still apply. Without precise alarms Android may delay completion. Running timers use the system chronometer. Pause, resume and add five minutes from the notification or widget. Extending changes the current countdown only, up to 180 minutes. The stopwatch counts up.

When a session finishes, **Start break** or **Start focus** opens Life OS to finish the session and begin the next one. Choose a subject before starting if you want study time logged. No notes, subject names or task titles appear on the public timer. Task and location notifications use Android’s private lock-screen visibility.

### Notification sounds

Open **Notification sounds** and choose a category. Focus, breaks, tasks and habits, work and home have independent Android sound settings. Tap **Choose → Sound**, select a tone, then return and tap the speaker to test it. The ongoing timer stays silent.

On Android 10 or later, **Add audio from phone** copies the selected local MP3, WAV, OGG or M4A (up to 5 MB) into the shared Notifications/Life OS folder. Select the new tone separately for each category. Android keeps this copy on the device even after uninstall. Delete unwanted copies with Files. On older Android versions, use the system sound picker directly.

## Home Screen Widgets

Long-press an empty space on your Android home screen → **Widgets** → **LIFE OS**:
1. **LIFE OS · To-Do List (`TodoWidgetProvider`)**: Shows today's tasks, remaining count, `+ Add` shortcut, and lets you tap any task directly on your home screen to check/uncheck it (synced into LIFE OS & Supabase on next open).
2. **LIFE OS · Quick Expenses (`ExpenseWidgetProvider`)**: Shows Today's spend, This Month's spend, Budget Left, latest transaction, and 1-tap `+ Food`, `+ Petrol`, `+ Other`, and `+ Expense` shortcuts.
3. **Life OS · Focus timer** shows the current timer, start, pause, resume and extension controls. You can also tap **Add timer widget** inside the lock-screen section if the launcher supports pinning. A widget works with notifications turned off.

## Verification

Run `npm test` for the browser and native bridge tests. For the native clock, compile `android/src/life/os/mobile/TimerClock.java` with `android/tests/TimerClockTest.java` using `javac -d <test-directory>`, then run `java -ea -cp <test-directory> life.os.mobile.TimerClockTest`. On a phone, test pause and resume while locked, extend once, verify the widget and app agree, and finish a short countdown. Check that a single completion alert uses the chosen sound and that the next phase starts once. Repeat with the stopwatch and after a reboot.

## Build

For a connected V2 build, supply the V2 project URL and client publishable key through `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`. Never embed a server secret or service role key. Install project dependencies with `npm ci`. Use a JDK (17 or newer), the Android SDK platform 35, build-tools 35.0.0, Bash and zip. Set `ANDROID_HOME`, `LIFEOS_KEYSTORE`, and `LIFEOS_STORE_PASS` and run `android/build-apk.sh`. The script builds the Android assets and writes a verified signed APK to `android/out/LIFE-OS.apk`. Use a private signing keystore with the alias `lifeos`; retain it for future updates to an installed copy. Increase the manifest version code for each release. To build the web deployment, run the usual `npm run build`.

## Work and home prompts

In Settings → Work & home alerts, save each place from that location. The work site is part of your private account. Home stays on the device. Work attendance is submitted only after confirmation. Dismiss a departure prompt if you are on a short break. Home displays yesterday’s unfinished planner tasks once a day, excluding shifts, breaks and demo items.

Chrome checks locations while the app is visible. In a direct Android build, select **Enable background alerts** and allow precise location, notification access and background location. Android may require choosing **Allow all the time** under app permissions, then returning to enable alerts. The OS delivers proximity events, which can be delayed or missed by power saving or poor GPS. Task names are kept out of the notification. Test on the device before relying on this for attendance. Disable background alerts to unregister both places.
