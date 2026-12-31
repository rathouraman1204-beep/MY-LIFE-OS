# Cloud, JARVIS, and V2 service status

## Cloud and account

Status: not connected.

The hybrid app syncs `life_os_records` through Supabase after owner login. The publishable key is supplied by environment configuration and is not stored in this repository. This build environment has no owner credentials and no publishable key.

V3 therefore keeps Room as the local source of truth. The outbox records local changes and does not upload them. Local create, edit, and delete continue to work offline.

Connecting sync needs the owner account and the publishable key provided outside git.

## JARVIS

Status: UI complete for this phase. AI integration intentionally deferred.

Built now:

- dedicated JARVIS screen
- user and assistant bubbles
- input and send
- conversation history and new conversation
- suggested prompts
- structured response layout
- attachment picker UI
- voice input that only fills the text field
- thinking indicator
- empty, disconnected, and preview states
- settings card for future configuration

Not built, by instruction:

- no model API calls
- no API keys
- no cloud JARVIS backend
- no generated answers presented as real AI

Disconnected mode states that no model was called. Preview mode is labeled and does not call a model.

The UI talks to `JarvisGateway`. A later AI service can replace `DisconnectedJarvisGateway` without redesigning the screen.

## V2 Android services

| Service | Status |
| --- | --- |
| Today widget | Present. Read-only snapshot |
| Task, spending, and focus widgets | Added as home-screen snapshots that open V3 |
| Focus timer notification | Ongoing notification with a live clock and Pause, Resume, and Finish. Private on the lock screen unless the user opts in. An exact alarm is used when Android allows it, with an inexact fallback otherwise. Restored after reboot, update, and time changes. Tested with Robolectric only |
| Local reminders | WorkManager reminder for today’s tasks, EMI, salary, and savings deadlines |
| Feed blocking and accessibility protection | Reels, Shorts, and experimental Snapchat section rules in `protection/FeedBlockerService.kt`, with Always and During focus modes. Unrecognized Snapchat layouts stay open. Full Snapchat blocking is a separate opt-in. Tested with Robolectric only. Schedules and temporary passes from V2 are not included |
| App limits | Daily limits use usage access and accessibility. Usage is counted from Android events and is not stored. A limit can be paused for 15 minutes or until midnight. Optional notification holding needs notification access and does not read notification text. Tested with Robolectric only |
| Website filtering | Local DNS filter through `VpnService`, plus address-bar checks in supported browsers. The adult list is the GPL-3.0 oisd NSFW Small list. The VPN turns itself off if DNS fails. Not verified on a phone |
| Place alerts | Not restored. Needs location permission and device verification |
| Lock-screen timer controls from the V2 service | Replaced by the V3 focus notification. Exact alarms are used only when the user has allowed them |
| JARVIS assist tile and protected browser | Not restored. JARVIS AI is deferred, and the protected browser belongs to the V2 protection flow |

### What still needs a phone

Robolectric covered the rules, status text, and permission explanations. A phone or emulator is still required to verify that:

- Snapchat layouts on the installed app are recognized, and chat and camera stay available when only sections are blocked;
- Vivo battery controls do not silently disconnect accessibility, the notification listener, or the VPN;
- only DNS traffic enters the tunnel, allowed lookups resolve, and the phone stays online across Wi-Fi, mobile data, sleep, and VPN revocation;
- another VPN, Private DNS, and browser secure DNS are detected or explained;
- notification holding snoozes only the intended notifications and returns them at midnight;
- exact alarms, the lock screen, and reboot recovery behave as the focus screen describes;
- no lookup history, message text, Snapchat content, or notification text is stored.

The current LIFE OS app remains the place unrestored services such as place alerts still run.
