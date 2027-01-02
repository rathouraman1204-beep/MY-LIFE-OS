# AMAX V3 global responsiveness investigation

Date: 2027-01-02

This report covers the Vivo lag report for AMAX 3.4.8: slow buttons, typing, navigation, and screen opens, including in airplane mode.

## What was measured

No Vivo phone was attached to this environment. `adb devices` listed no device. `/dev/kvm` is absent, so an Android emulator could not be started.

Because of that, this investigation did **not** capture:

- StrictMode violations from the Vivo
- Perfetto traces
- CPU usage while idle or typing
- Main-thread utilisation
- Java or native memory
- Garbage-collection frequency
- Thread count
- Database activity on the phone
- Debug versus profileable timings
- Startup, input, or navigation benchmarks

No before-and-after performance numbers are claimed. No responsiveness fix was shipped, because a cause was not measured.

## What was checked in source

These are code facts. They are not proven causes of the Vivo lag.

- `LifeOsViewModel.state` combines the Room and DataStore flows for preferences, accounts, transactions, tasks, habits, habit logs, journal, JARVIS, goals, savings, subjects, learning nodes, projects, coding, timer, work days, budgets, loans, contributions, study sessions, recent searches, outbox count, all habits, work settings, device preferences, loan payments, and all accounts into one `LifeOsUiState`.
- `LifeOsRoot` collects that whole state. `AppShell` and the visible screen receive it.
- `SearchScreen` filters the loaded lists during composition on each query change. That work is not wrapped in `remember`.
- Glass defaults to level 2. When blur is supported, `backdropSource` records the page into a `GraphicsLayer` on each draw.
- Production Room is built without `allowMainThreadQueries`.
- `SecretStore.get`, `CloudSession.status`, and the first `PlaceStore.load` read encrypted preferences on the calling thread. Whether those calls stall typing on the Vivo was not measured.
- The APK previously given for phone testing was a debug build. Debug-only timing was not compared with a profileable build on the same phone.

## Diagnostic build

Source version is now 3.4.9. It adds measurement tools and does not change finance, sync, or privacy behaviour.

- Debug builds enable StrictMode, named trace sections, frame-gap logging, and a global-state emission counter. The log is `files/amax-perf.log`, tag `AmaxPerf`.
- Settings → About → Typing check opens a screen with one ordinary text field and no database, network, observers, or glass effects. The screen shows median, p95, and worst keystroke-to-frame latency.
- The profileable APK is non-debuggable, marked profileable for shell tracing, and signed with the debug key so it can be installed for comparison.

## Verification run here

- `./gradlew testDebugUnitTest assembleDebug assembleProfileable`: 176 tests, 0 failures, 50 screenshot captures skipped because screenshot output was not requested.
- Startup benchmarks, input responsiveness, navigation timing, idle CPU, idle memory, live cloud sync, and on-device privacy checks were not run. No phone was available.

## What a phone run still needs

On the same Vivo, install the debug APK, open Typing check, type, then use the rest of the app. Repeat with the profileable APK. Capture Perfetto and the debug perf log before any fix is chosen.
