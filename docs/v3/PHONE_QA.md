# LIFE OS V3 phone QA

Use this on a real phone. VersionCode `14` has only been tested with Robolectric, which renders the real Compose screens without a device, keyboard, or system bars.

APK: `android-v3/releases/LIFE-OS-V3-debug.apk`  
Package: `life.os.mobile.v3`  
Version: `3.2.0` · versionCode `14`  
Install beside the current LIFE OS app. Do not uninstall the current app.

The phone report on 27 December 2026 used versionCode `11` and stopped early. Light onboarding left Today cards and drawer labels washed out. VersionCode `13` removed the blur setup entirely. Confirm readability on the phone.

## Install and data

1. Install the APK and confirm version `3.2.0`, versionCode `14`.
2. Finish onboarding with Light and the default Glass setting. Confirm all text on Today is readable.
3. Repeat in Dark and System from Settings.
4. Export a JSON backup from the current LIFE OS app.
5. In V3 open Settings → Backup & import, choose the file, review the counts, and tap Import now.
6. Compare accounts, transactions, loans, savings, tasks, habits, and journal counts.
7. Import the same file again and confirm the counts stay the same.
8. Force-stop V3, reopen it, and confirm the same counts and amounts.

## Navigation

- Switch between Today, Money, and JARVIS. Open Quick add with the round + button.
- Open the side menu and go to Work & salary. Back returns to the tab you came from.
- Raise Android's font size and confirm the bottom bar and forms stay usable.
- Back from any tab returns to Today.

## Module pass

- Today: add an expense, check Balance and Spent today, undo it, start and pause focus, mark worked, complete a task and a habit
- Money: transfer between accounts and confirm spending is unchanged; edit and delete a transaction; set a budget
- Loans & EMI: record a payment and check the confirmation
- Savings: deposit from a chosen account and withdraw
- Spending insights and What-if planner
- Work: set up pay, mark a day in the grid, record salary for the selected month
- Plan: tasks, calendar, habits, journal, reviews, insights
- Growth: focus countdown and stopwatch, learning, goals, projects, coding
- Reminders: deny permission once and confirm the fix is offered, then allow it
- Work: mark a day off and confirm pay is not reduced.
- Widgets: add all four. Tick a task, add an expense, and start, pause, and finish focus from the home screen.
- Keyboard: confirm the save button stays visible in the Add expense sheet

Report the screen, the tap, and what happened for any failure.
