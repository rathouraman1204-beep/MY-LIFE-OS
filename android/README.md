# LIFE OS for Android

This personal-install build bundles the web app for offline use. It needs Android 8 or newer and a current Android System WebView. It uses a separate app data directory. To bring cloud records across, sync the web app first, then connect the same Supabase project and account in the Android app. For local-only data, use Settings → Data Backups to export and restore a backup on a fresh install.

## Website and search keywords · 2.3 Preview 6

Save the APK to Downloads and update your existing personal preview from PowerShell in the platform-tools folder.

```powershell
.\adb.exe install -r "$env:USERPROFILE\Downloads\LifeOS-V2.3-Preview-6.apk"
```

1. Open **Settings → Feed blocker → Websites**. Enable **Website protection**. If you use Chrome or another supported external browser, check that **Protection health** reports granted and connected. The protected reader works even when Android Accessibility is off.
2. Scroll to **Blocked keywords**. Enter one word or phrase, such as `free games`, then select **Add** or press Enter. Up to 100 entries of 64 characters each are saved on this phone. No keywords are supplied by default. Use the × on an entry to remove it. Switch off **Keyword blocking** to pause the list while keeping domain rules in effect.
3. By default, `game` matches a word in a search or web address and leaves `games` alone. Turn on **Match inside words** to include longer words. Case, common separators and encoded spaces are handled locally. This is literal word matching. Wildcards and regular expressions are unsupported. Rules share the existing schedule, website counter, temporary site access and Always allow exceptions.
4. To test, choose an active schedule with no temporary pass. In **Open protected reader**, try the search `free games today` and the address `https://example.org/free-games`. With the sample rule enabled, both should be blocked before the reader navigates. A different search such as `study tips` should be permitted. Allowed searches in the reader go to DuckDuckGo. Remove the sample rule after testing.

The reader checks main navigations and search submissions. In external browsers the blocker checks only an exposed, unfocused address bar after navigation and requests Back on a match. A page may appear first, or the browser may ignore Back. Matching covers domains, paths and recognised search parameters such as q, query and search_query. Hidden or shortened URLs, private tabs, unsupported providers, text-only search bars and embedded browsers can escape detection. The blocker ignores unrelated query parameters, fragments, typed drafts, page contents, chats and passwords. It stores the configured list and aggregate counters. It does not log searches or send them to the LIFE OS backend. No additional Android permissions are needed.

## Accessibility switch and Snapchat checks · 2.3 Preview 5

This build is for the existing personal preview installation. Android owns the Accessibility switch. LIFE OS cannot grant itself access. When the switch is off all external blocking stops, including YouTube Shorts and Snapchat sections. A normal YouTube video remains available when only Shorts is selected. The 60-second timer applies only to the Snapchat diagnostic.

1. Save the APK in Downloads and update in place from PowerShell in your Android platform-tools folder. If Android reports a signature mismatch, stop and check the package. Uninstalling can erase local data.

   ```powershell
   .\adb.exe install -r "$env:USERPROFILE\Downloads\LifeOS-V2.3-Preview-5.apk"
   ```

2. In **Settings → Feed blocker**, select YouTube Shorts and Spotlight. Select Stories separately if you want Stories blocked. Keep **All of Snapchat** off to use messaging and camera. For testing, choose **Rules → All day** and save. Turn on **Life OS · Feed blocker** in Android Accessibility. Use the main service switch, separate from the optional shortcut.
3. Open **Protection health**. Check for **Granted** and **Connected**. For background alerts, enable notifications and tap **Start monitor**. After a confirmed revocation the monitor stops, even if the switch is turned back on later. You can restart it here. The optional monitor cannot operate the blocker without access. Alerts can be delayed or suppressed when Android stops the app or restricts notifications.
4. Test a YouTube Short first. If it closes, start **Check Snapchat layout**, open Spotlight directly, then switch back to LIFE OS. Check Stories in a separate run. The last result shows a section or an unknown layout, the start time, and whether the check finished or was interrupted. A detected section does not prove that Back closed the feed. If the section is detected but stays open, check the rule, schedule, active pass, counter and action error.
5. If it stops working again, open **Protection health → Diagnostics**. Note **Last observed switch off**, **Last disconnect**, **Last app exit** and the check result. A disconnection while access is granted differs from access being removed. The timestamp records the first time LIFE OS saw the switch off. If the process was stopped, this may be much later than the change. A process exit reason describes the entire app. It cannot prove what changed the permission.

Preview 5 keeps one opted-in diagnostic in private app preferences. It contains the last check's start time, phase, section label, counts and matching method. A new check replaces it. In a sudden shutdown the newest update may be missing. No message content, screenshots, raw controls, browsing history or URLs are saved by these diagnostics. A previous check never authorises a navigation action. Existing rules continue independently of the test. The additional selected-tab rule requires explicit tab semantics when Snapchat supplies a single generic clickable control. Layouts with no reliable signals still stay open.

### Optional read-only USB timing check

This is useful if the switch goes off while LIFE OS itself is stopped. Save `check-feed-access.sh` in Downloads. Keep the phone connected to a trusted computer and run this from PowerShell in platform-tools. Inspect the short text script first if desired. It runs through Android's shell over USB without installing anything or changing settings.

```powershell
Get-Content -Raw "$env:USERPROFILE\Downloads\check-feed-access.sh" | .\adb.exe shell -T "tr -d '\r' | sh"
```

Use the phone normally. The check samples about every five seconds for roughly 15 minutes. Ctrl+C ends it early. It prints only changes, plus the latest reported exit category when available. A missing or empty list and an unreadable setting are separate results. Confirm either in Android Settings. A process disappearing alone does not mean access was revoked. The latest exit may predate the test. ADB polling and USB charging can affect idle behaviour. Repeat unplugged using the app diagnostics if needed. No raw system logs, other service names or app activity need to be shared.

## Protection debugging · 2.3 Preview 4

### Install and reproduce safely

This is a physical-test build for the existing `life.os.mobile.preview` installation. Keep your data and update in place. With the APK in your Windows Downloads folder, run the following in PowerShell from the platform-tools folder.

```powershell
.\adb.exe devices -l
.\adb.exe install -r "$env:USERPROFILE\Downloads\LifeOS-V2.3-Preview-4.apk"
```

If Android reports a signature mismatch, stop and check the installed package. Uninstalling can erase local records. Unlock, open **Settings → Feed blocker**, check your existing rules and make sure the schedule is active. For these tests use the **All day** schedule and no temporary pass. Restore your normal schedule afterwards.

**Connected** means the service has a binding. An app can still hide its controls or change its layout. Start a fresh check for each target so a previous positive result does not obscure a miss.

1. In **Apps**, leave full Snapchat blocking off. Enable only Spotlight. Tap **Check Snapchat layout → Start check**, open Spotlight within a minute, then return to Life OS. Repeat separately for Stories and Discover. Check camera and chat after each test. A selected tab, a checked navigation item or a dedicated viewer can identify a section. The check reports only the section, counts and type of signal. Unknown or conflicting layouts stay open. Full Snapchat blocking is a separate opt-in fallback and includes chat and camera.
2. In **Websites**, enable website protection and the adult list. Wait for the domain count. Tap **Check browser**, visit the harmless site `example.org` in your usual browser, finish navigating and close the keyboard. Return within a minute. First test without a matching rule. Then add `example.org` to **Block**, save and repeat. Remove overlapping exceptions first. Expect Back to be requested only on the second run. Add the same domain to **Always allow**, save and verify the exception. Remove the test entries. Repeat in private mode. This exercises domain detection and policy without visiting explicit sites.
3. **No event** suggests checking the app package, enabled rule and subscription in Protection health. **No readable window** means Android delivered an event but the target window was unavailable. **No visible supported address bar** means a window was available but the browser did not expose a recognised control. Check with the toolbar visible and in full screen. **Domain received** means the local parser obtained a host. Review any reported exception, pass, schedule or rule result. **Back requested** means Android accepted the navigation request. Verify the browser actually left the page.
4. If a check misses, share only the browser or app name and version, the diagnostic label and counts, and whether it was private mode. Keep full logs, URLs, screen contents, messages and UI dumps private.

### Findings and changes

- Preview 3 listed only Instagram and YouTube at startup. Runtime subscriptions could add other apps, so that alone cannot establish what happened on your phone. The new configuration covers all supported packages, requests view IDs, includes clicks and focus changes, then narrows the subscription to enabled targets. Disabled rules are excluded in the event handler. A single delayed retry handles an initially missing window or late layout. A second foreground check guards against acting on an earlier app, URL or section.
- Snapchat previously missed layouts where selection and the icon are separate. A bounded traversal now recognises checked parents, selected collection items, nested navigation descriptions and viewer IDs. Camera, chat, ambiguous and unsupported views remain open with section-only settings. Localised labels, an app update or a private rendering surface can defeat these heuristics. The installed Snapchat build has not been observed.
- Browser filtering depended on an exact indexed toolbar resource. There is now a bounded fallback for supported toolbar IDs in other resource namespaces. It skips embedded page trees, password fields and focused controls. The parser handles display formatting, directional markers and unusual paths. The bundled adult list, per-device domain rules, subdomains, exceptions, optional search flags and schedules are evaluated locally. Diagnostics retain no addresses, page text, screenshots or message contents.
- The permission check previously treated a temporarily unreadable setting as access off. An unknown read now preserves the monitor preference and prompts a recheck. Confirmed revocation stops the monitor. Android owns Accessibility binding. Life OS never changes the switch. On rebind or unlock it refreshes enabled subscriptions. It clears pending callbacks and panels on teardown. The separate optional monitor observes permission changes, respects stop requests and only requests a foreground restart where permitted. Periodic checks can be delayed by Android. Recovery alerts require notifications and are rate-limited.
- Health distinguishes permission state, connection, temporary unavailability, panel failures, foreground monitor status, battery settings and the latest Android process exit when available. Crash and ANR records are process-wide. A record does not identify a particular service as the cause. There is no evidence from the phone to attribute these misses to Vivo power management, a crash or permission loss.

### Browser coverage and alternatives

The candidate packages cover Chrome, Chrome Beta, Brave, Edge, Firefox, Samsung Internet and two Vivo or stock browser variants. External filtering reacts after navigation. A page can appear before Back, and a site can stay visible if Back does not leave it. Private tabs work only if they expose the same control. Hidden toolbars, other browsers, most in-app browsers, embedded WebViews and unrecognised search URLs lack reliable coverage. Use **Open protected reader** for supported links when external controls are hidden. The reader checks destinations before navigation, with scripts disabled. A domain list cannot classify individual pages or every new site.

A local DNS filter using Android VpnService could cover more apps without reading encrypted page contents. It would require separate user consent, the active VPN slot, an ongoing foreground service, IPv4 and IPv6 routing, and a tested path for permitted DNS requests. Cached addresses, direct IPs, encrypted DNS and app-specific resolvers can still evade it. DNS cannot distinguish pages on a shared host. A hosted DNS filter would disclose lookups to that provider. This build adds no VPN, DNS redirection, TLS interception or browsing-history reporting.

### Physical regression run

Check your existing Reels and Shorts rules and one allowed screen in each app before and after the update. Enable the optional monitor only if desired. For a background test keep Life OS out of the foreground for at least 60 real minutes. At 0, 5, 15, 30 and 60 minutes alternate between normal phone use, feed switches, lock and unlock, removing Life OS from Recents, and Battery saver. Recheck known targets without reopening Life OS. If a test fails, capture the time and process status before launching Life OS again. Then check Protection health. Separately test a reboot after unlock, an in-place update and recovery after any unexpected process exit. Force stop is an intentional stop and is not a substitute for a process-death test.

On Vivo, look in Settings or iManager for Autostart, app background activity and high background power usage. If Android shows background restriction, review the per-app battery setting. Recents lock may help where offered. These settings vary between OriginOS and Funtouch OS. A battery exemption has a power cost. Check the diagnostic result before changing these settings.

For local troubleshooting, run these read-only commands in PowerShell. The exit history command requires Android 11 or newer. Keep the output local. No accessibility tree or full device log is required.

```powershell
.\adb.exe shell pidof life.os.mobile.preview
.\adb.exe shell dumpsys activity services life.os.mobile.preview
.\adb.exe shell dumpsys activity exit-info life.os.mobile.preview
.\adb.exe logcat -d -s LifeProtection:I
```

## Background protection · 2.3 Preview 3

Open **Settings → Feed blocker → Protection health**. Select at least one external rule first. Android Accessibility remains the only component that reads the selected controls and handles overlays. The new optional monitor is separate. Enable notifications, then choose **Start monitor** if you want the ongoing notification, recovery alerts and periodic checks. Stop it from the screen or notification. This stops background monitoring and leaves your feed rules in place. Turning off all rules also stops monitoring. Accessibility remains under your control in Android Settings.

**For Vivo and iQOO** look for Autostart in iManager or Settings, allow background activity and high background power usage for Life OS, then test again. If necessary review battery optimisation under All apps. If your Recents menu offers Lock, it can help when clearing apps. Names and availability vary between OriginOS and Funtouch OS releases. The health screen also gives steps for Oppo, Realme, Xiaomi, Redmi, Poco, OnePlus and Samsung. Android has no reliable public API to read all vendor toggles, so these are suggestions. An optimisation exemption can increase battery consumption.

### Interpreting a two-minute dropout

1. Enable the monitor and note Last connection. Lock and unlock the phone. After at least three minutes, try Reels and a normal Instagram message. Repeat after removing Life OS from Recents, with Battery saver, and after a longer idle interval.
2. If blocking fails, open Protection health and look at **Last disconnect**, **Last app exit** and **Recent events**. A new connection on opening Life OS can indicate that Android rebound the service. An enabled switch alone does not prove a binding. If Android reports a crash, low memory, an app update or a user stop, the time and description apply to the app process. Android may omit an exit record or give an ambiguous reason.
3. If access is allowed but the connection is down, tap **Check connection**. It can refresh live subscriptions or restart an opted-in monitor from the visible app. Only Android can bind the accessibility service. If it stays disconnected, use Android Accessibility to turn Life OS off and on again. Verify monitor status afterwards. If the connection is healthy and only one feed is missed, check the target app version and protection schedule.
4. Check a reboot and an in-place update separately. Unlock the phone before testing. Confirm your rules are still set. Revoke access and verify that blocking stops. Re-enable it only if desired. A force stop or Android task-manager Stop can prevent recovery and suppress notifications until you open the app again.

### Diagnostics for a connected development phone

With a trusted development phone already attached, run the following read-only commands from Android platform-tools. They target the preview package and fixed lifecycle messages only.

```
adb devices
adb shell pidof life.os.mobile.preview
adb logcat -d -v time -s LifeProtection:I
adb shell dumpsys activity services life.os.mobile.preview
adb shell dumpsys activity exit-info life.os.mobile.preview
```

Run the checks before the failure and again after it, ideally before reopening Life OS. Avoid sharing the full system dump, device serial or any unrelated logs. Android 11 and later may report process exit reasons. Only the latest 12 fixed lifecycle messages and diagnostic counters/timestamps are retained in private preferences. No screen contents, visited sites, URLs or account identifiers are included.

### Architecture and limits

FeedBlocker clears its reference and pending work on unbind or destruction and restores package subscriptions on a fresh system binding. PermissionManager checks the exact enabled component, notifications, background restrictions and normal manifest grants. No usage access, general overlay permission, direct battery exemption or new wake lock is requested by the monitor.

OverlayService is an opt-in, user-visible specialUse foreground service. It keeps an ongoing notification with a Stop action. It accepts a null sticky restart only when eligible. It never creates its own Accessibility connection. ServiceHealthManager uses a short disconnect grace period, persisted start backoff from one minute to an hour and a six-hour notification cooldown. The unique WorkManager check runs at most once per 15-minute interval and may be delayed. It does not launch a fresh background service from a worker. A visible app, eligible reboot or app-update broadcast can request a start. Android can refuse or delay it. Stopping the monitor, revoking access or turning off all targets cancels periodic checks. OEM management, Doze and Android 12–16 background restrictions still apply. Store distribution may require foreground special-use and Accessibility declarations and review.

## Protection controls

Update the existing preview in place. **Settings → Feed blocker** and **Focus → Feed blocker** open Protection. Existing Reels, Shorts and panel preferences carry over. Snapchat, website protection, strict search and temporary access start off. Preview panel uses your current appearance without changing counters or granting passes.

- **Apps** has independent Reels, Shorts, Spotlight, Stories and Discover rules. Full Snapchat also blocks camera and chat. Each new target has its own disclosure. For external apps, enable **Life OS · Feed blocker** in Android Accessibility. The connection indicator shows service availability only. Android can stop the service on force stop or with battery restrictions. Disable the relevant switches to pause, or revoke access in Android Settings.
- **Websites** has a bundled adult-domain list, user blocklist and optional strict search guard. Enter domains only, up to 200 per list. All rules cover subdomains. Always allow wins even over a more specific block or strict search rule. Use narrow exceptions for educational and health resources. The reader remains usable with website protection enabled even if the Accessibility service is disconnected.
- **Rules** controls all-day, running Focus (including stopwatch, excluding breaks) or daily local-time schedules. Start is inclusive, end exclusive, and overnight intervals work. The panel follows Classic or Iron Man and Light, Dark or System. Change its message or leave it blank. Return to Focus opens the timer. A temporary pass grants 1–30 minutes for one section, entire app if that was the selected rule, or exact hostname. Reopen the destination after granting. The device-wide cooldown runs for 1–1,440 minutes after the pass. Saving settings or ending the process cancels the pass. The cooldown survives restarts.

### How protection works

The Android service subscribes to the selected packages. ScreenDetector looks for visible resource identifiers, selected controls and viewer structure. It does not capture screenshots or read chat text. FeedRules supplies the Instagram and YouTube signatures. Snapchat section signatures are experimental. Missing or conflicting indicators let the screen stay open. **Check Snapchat layout** runs for 60 seconds. Open one section then return. Preview 5 saves the latest check locally as described above. Repeat for each section. App updates, localised labels, shared videos and inline previews can produce different results. Full-app blocking uses only the package.

Protection applies the schedule, current timer, domain policies, temporary access and daily statistics. The service rechecks the active window and requests Back for a recognised section or site, Home for full Snapchat. The optional ProtectionPanel uses an accessibility overlay. Android can reject the overlay, in which case a short text notice is attempted. The reader uses the same panel inline. Counters measure accepted navigation requests and reader blocks, so they cannot prove the destination closed. Check diagnostics on the Protection page. No general draw-over-apps privilege, microphone access, VPN or new network service is needed for these rules.

Settings, custom lists, cooldown and counts by rule stay in private device preferences, independent of login and cloud sync. Local diagnostics retain up to 12 service lifecycle labels and timestamps. There is no browsing history in the blocker. Matching uses the exposed address transiently and keeps an exact host only as needed for the panel or pass. No URLs, search terms or screen controls are logged or sent to JARVIS. The reader makes ordinary HTTPS requests to destinations and submits searches to DuckDuckGo. Websites may set first-party cookies. It is a limited script-free WebView with no Life OS bridge. It checks main navigations, not all network requests or embedded content.

### Website coverage and alternatives

Chrome, Chrome Beta, Brave, Edge, Firefox, Samsung Internet and compatible Vivo or stock browser variants are recognised by package and known toolbar IDs. Only a visible, unfocused address bar is checked. Pages can appear before Back and some cannot be dismissed. Hidden or trimmed URLs, in-app browsers, changed IDs and third-party clients can escape detection. Strict search rejects recognised Google and Bing search URLs without safe=active or adlt=strict respectively, and DuckDuckGo queries without kp=1. It cannot change provider settings, classify results, or inspect hidden query parameters. The reader submits searches through safe.duckduckgo.com.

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

For a connected V2 build, supply the V2 project URL and client publishable key through `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`. Never embed a server secret or service role key. Install project dependencies with `npm ci`. Use JDK 17 or 21, Gradle 8.10.2 on PATH, the Android SDK platform 35, build-tools 35.0.0, Bash and zip. Set `ANDROID_HOME`, `LIFEOS_KEYSTORE`, and `LIFEOS_STORE_PASS` and run `android/build-apk.sh`. The script builds the Android assets and writes a verified signed APK to `android/out/LIFE-OS.apk`. Use a private signing keystore with the alias `lifeos`; retain it for future updates to an installed copy. Increase versionCode in android/build.gradle for each release. Set LIFEOS_APPLICATION_ID=life.os.mobile.preview for an existing preview installation signed by the same key. Gradle merges the AndroidX WorkManager resources and manifest. To build the web deployment, run the usual `npm run build`.

## Work and home prompts

In Settings → Work & home alerts, save each place from that location. The work site is part of your private account. Home stays on the device. Work attendance is submitted only after confirmation. Dismiss a departure prompt if you are on a short break. Home displays yesterday’s unfinished planner tasks once a day, excluding shifts, breaks and demo items.

Chrome checks locations while the app is visible. In a direct Android build, select **Enable background alerts** and allow precise location, notification access and background location. Android may require choosing **Allow all the time** under app permissions, then returning to enable alerts. Android uses proximity events, passive fixes and a low-power network location fallback, which can be delayed or missed by power saving or poor GPS. Task names are kept out of the notification. Test on the device before relying on this for attendance. Disable background alerts to unregister both places.

On arrival, confirm the detected time to open a shift. A pending work alert gets one follow-up after roughly five minutes and expires after fifteen minutes. After leaving, confirm checkout to save hours on the arrival date in India. If you missed the alert, open Work and select **Missed checkout?** to enter the actual end time in IST. For shifts older than 23h 59m, Work shows the time field automatically. The server accepts shifts lasting one minute to 23h 59m and one work entry per arrival date. Pay follows your existing rate settings.

Attendance needs a connection. Work → Attendance & location history separates confirmed events in your account from recent location changes on the device. The location history stores up to 24 changes without coordinates. The saved places still require coordinates for distance checks.
