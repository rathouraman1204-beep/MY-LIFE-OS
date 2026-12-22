# LIFE OS for Android

This personal-install build bundles the web app for offline use. It needs Android 8 or newer and a current Android System WebView. It uses a separate app data directory. To bring cloud records across, sync the web app first, then connect the same Supabase project and account in the Android app. For local-only data, use Settings → Data Backups to export and restore a backup on a fresh install.

## Protection · 2.3 Preview 2

Update the existing preview in place. **Settings → Feed blocker** and **Focus → Feed blocker** open Protection. Existing Reels, Shorts and panel preferences carry over. Snapchat, website protection, strict search and temporary access start off. Preview panel uses your current appearance without changing counters or granting passes.

- **Apps** has independent Reels, Shorts, Spotlight, Stories and Discover rules. Full Snapchat also blocks camera and chat. Each new target has its own disclosure. For external apps, enable **Life OS · Feed blocker** in Android Accessibility. The connection indicator shows service availability only. Android can stop the service on force stop or with battery restrictions. Disable the relevant switches to pause, or revoke access in Android Settings.
- **Websites** has a bundled adult-domain list, user blocklist and optional strict search guard. Enter domains only, up to 200 per list. All rules cover subdomains. Always allow wins even over a more specific block or strict search rule. Use narrow exceptions for educational and health resources. The reader remains usable with website protection enabled even if the Accessibility service is disconnected.
- **Rules** controls all-day, running Focus (including stopwatch, excluding breaks) or daily local-time schedules. Start is inclusive, end exclusive, and overnight intervals work. The panel follows Classic or Iron Man and Light, Dark or System. Change its message or leave it blank. Return to Focus opens the timer. A temporary pass grants 1–30 minutes for one section, entire app if that was the selected rule, or exact hostname. Reopen the destination after granting. The device-wide cooldown runs for 1–1,440 minutes after the pass. Saving settings or ending the process cancels the pass. The cooldown survives restarts.

### How protection works

The Android service subscribes to the selected packages. ScreenDetector looks for visible resource identifiers, selected controls and viewer structure. It does not capture screenshots or read chat text. FeedRules supplies the Instagram and YouTube signatures. Snapchat section signatures are experimental. Missing or conflicting indicators let the screen stay open. **Check Snapchat layout** runs for 60 seconds. Open one section then return. Only a section label is kept in memory. Repeat for each section. App updates, localised labels, shared videos and inline previews can produce different results. Full-app blocking uses only the package.

Protection applies the schedule, current timer, domain policies, temporary access and daily statistics. The service rechecks the active window and requests Back for a recognised section or site, Home for full Snapchat. The optional ProtectionPanel uses an accessibility overlay. Android can reject the overlay, in which case a short text notice is attempted. The reader uses the same panel inline. Counters measure accepted navigation requests and reader blocks, so they cannot prove the destination closed. Check diagnostics on the Protection page. No general draw-over-apps privilege, microphone access, VPN or new network service is needed for these rules.

Settings, custom lists, cooldown and counts by rule stay in private device preferences, independent of login and cloud sync. There is no event history. Matching uses the exposed address transiently and keeps an exact host only as needed for the panel or pass. No URLs, search terms or screen controls are logged or sent to JARVIS. The reader makes ordinary HTTPS requests to destinations and submits searches to DuckDuckGo. Websites may set first-party cookies. It is a limited script-free WebView with no Life OS bridge. It checks main navigations, not all network requests or embedded content.

### Website coverage and alternatives

Chrome, Chrome Beta, Brave, Edge, Firefox and Samsung Internet are recognised by package and known toolbar IDs. Only a visible, unfocused address bar is checked. Pages can appear before Back and some cannot be dismissed. Hidden or trimmed URLs, in-app browsers, changed IDs and third-party clients can escape detection. Strict search rejects recognised Google and Bing search URLs without safe=active or adlt=strict respectively, and DuckDuckGo queries without kp=1. It cannot change provider settings, classify results, or inspect hidden query parameters. The reader submits searches through safe.duckduckgo.com.

The local snapshot comes from [oisd NSFW Small](https://nsfw-small.oisd.nl/domainswild) by Stephan van Ruth. See android/res/raw/oisd_nsfw_small.txt for source metadata and android/res/raw/oisd_license.txt for the [GPLv3 license](https://github.com/sjhgvr/oisd/blob/main/LICENSE). To refresh, replace the wildcard file with a reviewed snapshot and rerun DomainRulesTest before bundling. The list can miss new sites or overblock legitimate domains.

An [Android VPN service](https://developer.android.com/develop/connectivity/vpn) could filter more apps before connection. It requires separate consent, foreground operation and reliable forwarding. It takes the single VPN slot per profile. DNS filtering sees hostnames only, can miss encrypted DNS, cached addresses and direct IPs, and cannot distinguish URL paths. Sending DNS to a third-party filter would also share destination metadata. This release leaves the existing VPN and DNS configuration untouched.

### Phone checks

1. Preview both styles with large fonts. Start a Focus session and check the remaining time. Check Return to Focus, then a short pass, expiration and cooldown.
2. Open an Instagram conversation, profile and Reel. Compare a regular YouTube video with a Short. Test Snapchat camera and chat first with full blocking off. Check each section separately, then the whole-app switch. Disable any rule that closes the wrong screen.
3. Use example.org as a temporary custom block. Check the reader and your browser, then add the same domain to Always allow and retest. Remove both test entries. Check the browser detection indicator.
4. Retest after restart, outside a scheduled interval and with Accessibility off. Report only version, section, detection label and counter change for mismatches. No private screen content is needed.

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
