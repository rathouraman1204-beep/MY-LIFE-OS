# LIFE OS V3 phone QA

Use this on a real phone. VersionCode `16` has only been tested with Robolectric, which renders the real Compose screens without a device. Keyboard and system bar spacing were simulated. No phone was connected for this build.

APK: `android-v3/releases/LIFE-OS-V3-debug.apk`  
Package: `life.os.mobile.v3`  
Version: `3.4.6` · versionCode `22`  
Install beside the current LIFE OS app. Do not uninstall the current app.

The phone report on 27 December 2026 used versionCode `11` and stopped early. Light onboarding left Today cards and drawer labels washed out. VersionCode `13` removed the blur setup entirely. VersionCode `15` adds translucent cards and blurs only the content behind the bottom bar. Confirm readability on the phone. VersionCode `16` adds Snapchat rules, app limits, notification holding, website filtering, and focus alarms. Those still need a phone check.

## Install and data

1. Install the APK and confirm version `3.4.6`, versionCode `22`.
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

AMAX never turns these permissions on for you. Each screen explains the permission before it opens Android settings. If Vivo disconnects a service, the feature should show as unavailable and offer the recovery steps.

- Open Protection from the side menu. Turn on Instagram Reels and allow accessibility access. Status should change from Needs access to Active.
- Open Reels and confirm AMAX goes back and notifies you. Instagram messages should still work. Repeat with YouTube Shorts and a regular video.
- Pause and resume from the notification. Check what the lock screen shows with sensitive content hidden.
- Choose During focus and confirm blocking follows the timer. Use Pause, Resume, and Finish on the focus notification.
- Turn accessibility access off and confirm the status notification disappears and the app no longer says Active.
- Snapchat: leave Block all of Snapchat off. Turn on Spotlight, Stories, and Discover. Open chat and confirm it stays open. Open Spotlight, Stories, and Discover and confirm AMAX leaves those sections. An unrecognized layout should stay open. Then try Block all of Snapchat and confirm it leaves the app, including chat.
- Payment apps: with AMAX accessibility on, open Protection and confirm Payment apps explains that Paytm, Google Pay, and similar apps stop while accessibility is on. Tap Turn off AMAX accessibility, confirm those payment apps open, then turn AMAX protection back on. Google Pay may need a phone restart after accessibility is turned off.
- App limits: allow usage access, set a short limit on one app, and confirm AMAX goes Home and shows the block screen when the time is used. Pause the limit for 15 minutes and confirm the app opens again. AMAX, the launcher, Settings, and the phone app should not accept a limit.
- Notification holding: turn it on only after a limit exists, allow notification access, and confirm a clearable notification from the limited app is held after the limit. Calls, alarms, and AMAX notifications should still appear. Held notifications should return at midnight.
- Website filter: approve the VPN only after reading the explanation. Confirm a blocked domain fails to open and a normal site still loads. Turn the filter off and confirm browsing still works. If another VPN or Private DNS is on, the screen should say domain filtering cannot run. With the browser filter on, a blocked search term in Chrome should go back, including a longer search that contains the term. Removing that term should ask for the search lock password. AMAX should not keep the address.
- Revoke accessibility, usage, or notification access and confirm the matching feature stops and explains how to restore it.
- Reboot the phone with a rule on and confirm protection does not claim to be Active until the service connects again.

## Places

These checks have not been run on a phone.

- Open Settings → Places. Allow location, all-the-time location, and notifications only after the screen asks.
- Stand at the office and tap Save current location for Office. Repeat at Home and Gym.
- Turn on Place checks. At the office, tap Check now and confirm a Checked in at the office notification and a work start time.
- Leave the office, check again, and confirm a Checkout notification. Tap Mark checkout done and confirm the work end time is saved.
- Confirm a JSON backup does not contain the saved coordinates.

## Focus timer

- Start a countdown and confirm the notification shows Pause, Resume, and Finish.
- If exact alarms are allowed, the countdown should end on time. If they are denied, the screen should say the alert may be late and offer the settings page. AMAX must not turn the permission on itself.
- Lock-screen content should stay private unless Always show controls on lock screen is on.
- Reboot during a running countdown and confirm the notification and alarm return.
- Finish should show a completion alert without taking over the screen.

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
