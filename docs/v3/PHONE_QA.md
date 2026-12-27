# LIFE OS V3 phone QA

This build environment cannot run an emulator. `/dev/kvm` is missing, the CPU reports no `vmx`/`svm` flags, the Android emulator binary is not installed, and `adb devices` is empty. Visual QA has not been performed here.

APK: `android-v3/releases/LIFE-OS-V3-debug.apk`  
Package: `life.os.mobile.v3`  
Expected version after this pass: `3.0.0-dev.9`  
This installs beside the current LIFE OS app. Do not uninstall the current app.

## Install

1. Download the APK on the phone.
2. Allow install from that source if Android asks.
3. Confirm the installed version is `3.0.0-dev.9`.
4. Open **LIFE OS V3**.
5. Finish onboarding with Light or Dark.

## Data

1. In the current LIFE OS app, export a JSON backup. Do not wipe that app.
2. In V3, open Backups and import that file.
3. Write down the import message and the live counts for accounts, transactions, loans, savings, tasks, habits, and journal.
4. Compare those counts with the current app.
5. Force-stop V3, reopen it, and confirm the same counts and a few known amounts.

## Screen pass

Open each screen from the drawer and use its main action:

- Today, Money, JARVIS
- Transactions: add an expense with an account and date; add a transfer between two accounts
- Accounts: add, edit, transfer, archive, restore
- Budgets: set a category limit and an overall `__TOTAL__` cap
- EMI: add or open a loan, log one payment, confirm a transaction appears
- Savings: create a goal with a target date, contribute, withdraw a smaller amount
- Salary & work: save pay rule and payment day, mark a past date, mark salary expected, then mark received
- Calendar: month, week, day; confirm one salary event on the payment day, the EMI due day, and a task
- Planner, Habits, Journal, Goals, Learning, Projects, Coding, Focus
- Analytics, What-if, Weekly Review, Monthly Review, Insights
- Search, Notifications, Settings (Light, Dark, glass), Backups
- Digital Protection and Phone services should say those services are not reconnected

## Journey

1. Save salary amount and payment day.
2. Open Calendar and select that salary date. Confirm one expected salary event.
3. Mark salary expected, then mark salary received. Confirm only one managed salary row for the month, and that Calendar shows received.
4. Contribute to a savings goal, then withdraw a smaller amount.
5. Log one EMI payment.
6. Open Transactions and confirm salary, savings transfers, and the EMI expense.
7. Open Today and Money and confirm available balance changed, and that the savings transfer did not count as spending.
8. Switch Light and Dark and confirm text stays readable.
9. Restart the app and confirm the new records remain.

## Report back

For each failed step, send the screen name, what you tapped, and what happened. A successful Gradle build is not a substitute for this pass.
