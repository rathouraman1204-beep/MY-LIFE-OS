# LIFE OS for Android

This personal-install build bundles the web app for offline use. It needs Android 8 or newer and a current Android System WebView. It uses a separate app data directory. To bring cloud records across, sync the web app first, then connect the same Supabase project and account in the Android app. For local-only data, use Settings → Data Backups to export and restore a backup on a fresh install.

## Feed blocker · 2.3 Preview 1

The Android APK adds **Settings → Feed blocker** and **Focus → Feed blocker**. Both feeds are off by default. Choose Instagram Reels or YouTube Shorts, review the disclosure and, if you agree, enable **Life OS · Feed blocker** in Android Accessibility. The service can appear under Installed apps or Downloaded services. Return to Life OS to verify the connection. Enabling a second feed requires its own confirmation. If Android restricts a downloaded APK, verify its origin and signature before deciding whether to allow restricted settings in Android app info.

Android accessibility access is powerful. The service receives events scoped to the standard Instagram and YouTube packages and ignores disabled feeds. It checks the foreground window, visible control identifiers, selected state and dimensions. When a known viewer matches, it requests Android Back. The optional floating confirmation is a brief, non-interactive accessibility overlay. It needs no general display-over-apps permission. This feature does not collect message text, screenshots, videos or app usage time. Only switches and local daily counts of accepted Back requests are stored in private Android preferences, outside cloud sync and JARVIS.

The switches apply to the phone and remain in force when the app closes or the account signs out. Turn both off to pause, or turn off the service in Android Accessibility to revoke access. Android can stop services after a force stop or battery restrictions. The connection indicator cannot verify compatibility with your version of Instagram or YouTube.

### Test on your phone

1. With Reels enabled, open an Instagram conversation and a profile, then open the Reels tab. Only the last action should trigger Back. Also test a shared Reel, which may use a different viewer.
2. With Shorts off, check a regular YouTube video and a Short. Enable Shorts, then retest both. Check that the regular video continues to work.
3. Try again after leaving Life OS and after a phone restart. Turn switches off and verify the feeds open normally.
4. A brief flash of video is possible. Inline previews, browsers, alternate packages and interfaces that omit known control IDs may get through. If a normal screen closes, disable that feed. For a mismatch, report the app version, entry point and whether the daily counter changed. Do not send private screen content.

## JARVIS on Android

For V2.1 or earlier V2.2 previews, install 2.2 Preview 5 as an update and open Life OS once. Keep the existing installation and its local data. If Android reports a signature mismatch, check the installed build before doing anything else.

1. Search Android Settings for **Digital assistant app** and select **Life OS V2** or **JARVIS** if listed. On phones set up to launch the assistant with the power button, hold it while unlocked.
2. If your phone filters the list of assistants, edit Quick Settings and add the **JARVIS** tile. The microphone in the JARVIS composer also opens the panel.
3. Allow microphone access with **Speak** on the first launch if needed. After that, the visible panel listens once on launch while unlocked. Tap **Stop** to change language or turn off **Listen on launch and send voice requests**. Android's speech service may process audio remotely.
4. From another app, say “Add 60 rupees for soup” or “Petrol ke 150 rupay add kar de”. The panel shows a short receipt with **Undo** and **Done**, then returns to the previous app. Undo is available for 6.5 seconds or until dismissal with touch exploration enabled. Test the media volume and install an English or Hindi offline voice for automatic spoken replies.

Only explicit typed or final spoken commands with one clear INR amount and a recognized food or fuel category qualify. The last quick expense account or the single active non-demo account is used. If needed, save a real expense through the form first to select the account. Suspected duplicates within one minute, ambiguous expenses, timers, tasks and projects retain review. Tap **Stop** to type, then **Send**. For manual entries, tap **Add expense** or choose a preset on the Quick Expenses widget. The native sheet lets you enter an amount, choose a category and account, add a note and save without opening the main app. The hidden WebView only handles data and sync. It never expands into the editor.

The panel checks the signed-in owner and uses the same local transaction database as the app. A valid previously verified session is required offline. Saving and Undo both queue the change atomically. If the panel closes before upload finishes, normal Life OS sync retries the queued record. A local receipt confirms a saved expense, not completed cloud delivery.

The panel accepts system UI and same-app launches. Use the Quick Settings tile or in-app mic if the manufacturer's power shortcut lacks Android's status bar permission. JARVIS ignores caller text and screen contents. The pending draft expires in 90 seconds. General questions are sent to Groq and saved to your V2 account. The server can include up to four prior Groq exchanges. Public lookups use the current topic only. No model output triggers a local action.

### V2.2 Preview 3 cloud setup

This build uses the authenticated `jarvis` endpoint with the V2 Groq secret. See [JARVIS](../docs/backend/JARVIS.md) for setup, privacy and search limits. After a successful spoken expense, Android reads a short receipt without the account name.

### Previous V2.2 Preview 1 cloud setup (OpenAI only)

Apply `0013_jarvis_openai.sql` after the V2 budget and owner migrations, then deploy `jarvis-openai` with JWT verification. In the V2 project's Edge Function secrets set `OPENAI_API_KEY` for an OpenAI API project with billing and `gpt-6-luna` access. Keep secrets out of the web build and APK. Reopen JARVIS to refresh its status. The prior endpoint remains available for older builds.

The service estimates cost using the configured exchange rate and tax multiplier. Check the model pricing before adjusting the rates in the SQL routines. A failed stream with unknown final usage retains its budget reservation. No paid OpenAI web search tools are enabled.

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

The Android layout regression test in `android/tests/robolectric/ExpenseEditorTest.java` uses JUnit 4.13.2 and Robolectric 4.14.1 with Android API 35 and native graphics. Run it with `ExpenseEditor.java` on the test classpath. It covers compact widths, increased font size, account selection, validation, scrolling to Save with limited height and retrying after a save error.

Run `npm test` for the browser and native bridge tests. For the native clock, compile `android/src/life/os/mobile/TimerClock.java` with `android/tests/TimerClockTest.java` using `javac -d <test-directory>`, then run `java -ea -cp <test-directory> life.os.mobile.TimerClockTest`. On a phone, test pause and resume while locked, extend once, verify the widget and app agree, and finish a short countdown. Check that a single completion alert uses the chosen sound and that the next phase starts once. Repeat with the stopwatch and after a reboot.

## Build

For a connected V2 build, supply the V2 project URL and client publishable key through `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`. Never embed a server secret or service role key. Install project dependencies with `npm ci`. Use a JDK (17 or newer), the Android SDK platform 35, build-tools 35.0.0, Bash and zip. Set `ANDROID_HOME`, `LIFEOS_KEYSTORE`, and `LIFEOS_STORE_PASS` and run `android/build-apk.sh`. The script builds the Android assets and writes a verified signed APK to `android/out/LIFE-OS.apk`. Use a private signing keystore with the alias `lifeos`; retain it for future updates to an installed copy. Increase the manifest version code for each release. To build the web deployment, run the usual `npm run build`.

## Work and home prompts

In Settings → Work & home alerts, save each place from that location. The work site is part of your private account. Home stays on the device. Work attendance is submitted only after confirmation. Dismiss a departure prompt if you are on a short break. Home displays yesterday’s unfinished planner tasks once a day, excluding shifts, breaks and demo items.

Chrome checks locations while the app is visible. In a direct Android build, select **Enable background alerts** and allow precise location, notification access and background location. Android may require choosing **Allow all the time** under app permissions, then returning to enable alerts. Android uses proximity events, passive fixes and a low-power network location fallback, which can be delayed or missed by power saving or poor GPS. Task names are kept out of the notification. Test on the device before relying on this for attendance. Disable background alerts to unregister both places.

On arrival, confirm the detected time to open a shift. A pending work alert gets one follow-up after roughly five minutes and expires after fifteen minutes. After leaving, confirm checkout to save hours on the arrival date in India. If you missed the alert, open Work and select **Missed checkout?** to enter the actual end time in IST. For shifts older than 23h 59m, Work shows the time field automatically. The server accepts shifts lasting one minute to 23h 59m and one work entry per arrival date. Pay follows your existing rate settings.

Attendance needs a connection. Work → Attendance & location history separates confirmed events in your account from recent location changes on the device. The location history stores up to 24 changes without coordinates. The saved places still require coordinates for distance checks.
