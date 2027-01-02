# AMAX (LIFE OS V3) native Android

This is the native Kotlin / Jetpack Compose app. It installs beside the current hybrid LIFE OS app and does not replace it.

## Identity

- Package: `life.os.mobile.v3`
- Current source version: `3.4.13`
- Current versionCode: `28`
- Navigation: Today, Money, and JARVIS in the bottom bar. Work, Planning, and Growth are in the side menu.
- Text size follows Android's font and display settings.
- Days off earn a normal day's pay. Only unpaid leave is deducted.
- Light, Dark, and System themes with optional translucent glass cards and blur behind the floating bottom bar (Android 12+)
- JARVIS is a disconnected or preview interface. It does not call a model and does not claim access to LIFE OS records as AI.

## Build

```bash
cd android-v3
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. The side-by-side download copy is `releases/LIFE-OS-V3-debug.apk`.

## Screenshots

```bash
./gradlew testDebugUnitTest --tests '*Capture*' -Pscreenshots=/tmp/shots -Proutes=today,money,today@empty
```

## Install beside the current app

1. Keep the current LIFE OS app installed.
2. Install the V3 debug APK.
3. Finish onboarding.
4. To bring records, export a JSON backup from the current app and import it in V3 under Settings → Backup & import.
5. Compare the counts shown after import, then force-stop V3 and reopen it.

The backup does not contain the active timer, the unsynced outbox, or V2 device settings such as places and protection. Those stay in the current app.

Protection can block Instagram Reels, YouTube Shorts, and chosen Snapchat sections after you allow accessibility access. Snapchat section detection uses the current tab labels, including "spotlight tap" and "stories tap", and a tap on that tab. Chat and camera stay available. An unrecognized layout stays open. Blocking all of Snapchat is a separate opt-in and includes chat and camera.

Payment apps such as Paytm, Google Pay, PhonePe, and WhatsApp Pay refuse to run while an unrecognized accessibility service is on. AMAX cannot hide that access. Protection includes Turn off AMAX accessibility for payments. Turn AMAX protection back on in Accessibility settings after paying. Google Pay may also need a phone restart.

Daily app limits need usage access and accessibility access. Reaching a limit sends you Home and shows a block screen. You can pause a limit for 15 minutes or until midnight. Holding notifications from an app that is over its limit is optional and needs notification access. AMAX does not read notification text.

The website filter can block chosen domains and adult domains with a local VPN that handles DNS only, and it can check the address bar of supported browsers for blocked domains and search terms. A search term matches anywhere in the search, including inside a longer word. Removing a search term, turning off the browser filter, or removing an app limit needs the search lock password. The VPN stays off until you approve it. Another VPN or Private DNS can stop domain filtering.

The focus timer can show an ongoing notification with Pause, Resume, and Finish. An exact alarm is used only when Android allows it. Otherwise the alert may be late. Lock-screen controls stay private unless you choose to show them.

These protection and timer features have been tested with Robolectric only. They have not been verified on a phone.

Home, Office, and Gym can be saved on this phone from Settings → Places. Place checks look about every 10 minutes. Arriving at the office sends a check-in notification and records the work start. Leaving the office sends a checkout notification with Mark checkout done. Home finish-work questions wait until cloud AI is ready. Gym rules are not added yet. Saved coordinates stay encrypted on the phone and are left out of the JSON backup. AMAX opens on the owner sign-in screen. After a saved session is restored, Settings → Cloud keeps account, password, logout, and sync controls. Cloud sync uses MY LIFE OS V2 Staging and `life_os_records`. V2 place alerts stay unavailable.
