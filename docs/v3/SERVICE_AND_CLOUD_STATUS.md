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
| Focus timer notification | Ongoing notification while the timer is running or paused |
| Local reminders | WorkManager reminder for today’s tasks, EMI, salary, and savings deadlines |
| Feed blocking and accessibility protection | Not restored. The V2 service is a large accessibility implementation and was not device-tested here |
| Place alerts | Not restored. Needs location permission and device verification |
| Lock-screen timer controls from the V2 service | Replaced only by the V3 focus notification. The V2 exact-alarm controls were not ported |
| JARVIS assist tile and protected browser | Not restored. JARVIS AI is deferred, and the protected browser belongs to the V2 protection flow |

The current LIFE OS app remains the place those unrestored services still run.
