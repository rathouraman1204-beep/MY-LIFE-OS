# LIFE OS V3 phone QA

Use this on a real phone. VersionCode `15` has only been tested with Robolectric, which renders the real Compose screens without a device. Keyboard and system bar spacing were simulated.

APK: `android-v3/releases/LIFE-OS-V3-debug.apk`  
Package: `life.os.mobile.v3`  
Version: `3.3.0` · versionCode `15`  
Install beside the current LIFE OS app. Do not uninstall the current app.

The phone report on 27 December 2026 used versionCode `11` and stopped early. Light onboarding left Today cards and drawer labels washed out. VersionCode `13` removed the blur setup entirely. VersionCode `15` adds translucent cards and blurs only the content behind the bottom bar. Confirm readability on the phone.

## Install and data

1. Install the APK and confirm version `3.3.0`, versionCode `15`.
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
- Scroll Today and Money. Content should pass behind the floating bar, labels on the bar should stay sharp, and the last item should scroll clear of it.
- Check the bar with gesture and three-button navigation. In JARVIS, opening the keyboard should hide the bar.
- Try Glass Off, Subtle, and Full, and Android's Remove animations setting.

## Protection

- Open Protection from the side menu. Turn on Instagram Reels and allow accessibility access. Status should change from Needs access to Active.
- Open Reels and confirm AMAX goes back and notifies you. Instagram messages should still work. Repeat with YouTube Shorts and a regular video.
- Pause and resume from the notification. Check what the lock screen shows with sensitive content hidden.
- Choose During focus and confirm blocking follows the timer. Use Pause, Resume, and Finish on the focus notification.
- Turn accessibility access off and confirm the status notification disappears and the app no longer says Active.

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
