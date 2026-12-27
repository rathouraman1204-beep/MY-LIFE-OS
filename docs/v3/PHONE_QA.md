# LIFE OS V3 phone QA

Use this on a real phone. This build environment cannot run the app.

APK: `android-v3/releases/LIFE-OS-V3-debug.apk`  
Package: `life.os.mobile.v3`  
Version: `3.0.0` · versionCode `12`  
Install beside the current LIFE OS app. Do not uninstall the current app.

## Install and data

1. Install the APK and confirm version `3.0.0`.
2. Finish onboarding with Light or Dark.
3. Export a JSON backup from the current LIFE OS app.
4. Import it in V3 Backups.
5. Compare accounts, transactions, loans, savings, tasks, habits, and journal counts.
6. Force-stop V3, reopen it, and confirm the same counts and amounts.

## Module pass

- Today: balances, 7-day spending, salary or EMI due, savings progress, tasks, habits, study
- Calendar: month, week, day; open a salary, EMI, savings, or task event
- Salary & work: save pay rule, mark a date, mark expected, then received; confirm one salary row
- EMI: log a payment and confirm the expense and payment history
- Savings: contribute and withdraw; confirm transfers, not spending
- Transactions, accounts, budgets, analytics, what-if
- Planner: add a timed task with category and priority
- Goals: set a date and link a savings goal
- Focus: choose a subject, stop the timer, log minutes, delete a session
- Habits, journal, learning, projects, coding
- Notifications: turn on and confirm today’s due items are listed
- Settings: light, dark, glass, study target
- Backups: export and re-import

## Journey

1. Save salary and payment day.
2. Confirm Calendar shows that salary date.
3. Mark expected, then received.
4. Contribute to savings, withdraw a smaller amount, log one EMI.
5. Confirm Transactions, Today, and the monthly review changed.
6. Switch Light and Dark.
7. Restart and confirm the new records remain.

Report the screen, the tap, and what happened for any failure.
