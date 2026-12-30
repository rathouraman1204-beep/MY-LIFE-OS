# LIFE OS V3 phone QA

Use this on a real phone. VersionCode `13` has only been tested with Robolectric, which renders the real Compose screens without a device, keyboard, or system bars.

APK: `android-v3/releases/LIFE-OS-V3-debug.apk`  
Package: `life.os.mobile.v3`  
Version: `3.1.0` · versionCode `13`  
Install beside the current LIFE OS app. Do not uninstall the current app.

The phone report on 27 December 2026 used versionCode `11` and stopped early. Light onboarding left Today cards and drawer labels washed out. VersionCode `13` removes the blur setup entirely. Confirm readability on the phone.

## Install and data

1. Install the APK and confirm version `3.1.0`, versionCode `13`.
2. Finish onboarding with Light and the default Glass setting. Confirm all text on Today is readable.
3. Repeat in Dark and System from Settings.
4. Export a JSON backup from the current LIFE OS app.
5. In V3 open Settings → Backup & import, choose the file, review the counts, and tap Import now.
6. Compare accounts, transactions, loans, savings, tasks, habits, and journal counts.
7. Import the same file again and confirm the counts stay the same.
8. Force-stop V3, reopen it, and confirm the same counts and amounts.

## Navigation

- Switch between Today, Money, Plan, Growth, and Work.
- Open JARVIS and Settings from the top bar. Back returns to the tab you came from.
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
- Keyboard: confirm the save button stays visible in the Add expense sheet

Report the screen, the tap, and what happened for any failure.
