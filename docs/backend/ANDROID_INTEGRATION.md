# LIFE OS V2.0 — Android Native Integration Specification (For OpenAI Codex)

**Scope:** Reference specification for `android/` (`life.os.mobile`). Backend agent did **not** modify any `.java` or `.xml` files.  
**Target Device:** Android Vivo smartphone (FuntouchOS / OriginOS battery management considerations).

---

## 1. Existing Native Components Observed

- `MainActivity.java`: Loads Vite bundle from `https://appassets.androidplatform.net/` inside `WebView`; exposes `window.prompt("lifeos:<cmd>", value)` bridge (`src/lib/androidTimers.ts`, `src/lib/androidBridge.ts`).
- `Timers.java`: Channels `timer_progress_v2` (ongoing lock-screen chronometer with Pause/Resume), `timer_alerts_v2` (high-importance alarm notifications + wake lock + "Start break"/"Start focus" action), `daily_reminders_v1`.
- `Reminders.java`: Schedules up to 16 local `AlarmManager` slots with `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` recovery.
- `TodoWidgetProvider.java` & `ExpenseWidgetProvider.java`: Home-screen widgets syncing snapshot & pending task toggles via `SharedPreferences`.

---

## 2. Notification Channels to Maintain / Add in V2

| Channel ID | Name | Importance | Sound / Vibration | Lock Screen |
| :--- | :--- | :--- | :--- | :--- |
| `timer_progress_v2` | Running timers | `DEFAULT` | Silent, no vibration | `VISIBILITY_PUBLIC` |
| `timer_alerts_v2` | Focus & break alerts | `HIGH` | Custom local sound / default alarm + vibration | `VISIBILITY_PUBLIC` |
| `daily_reminders_v1` | Tasks, habits & care | `HIGH` | User-chosen local sound | `VISIBILITY_PUBLIC` (or `PRIVATE` if privacy mode) |
| `work_attendance_v2` | Shift & geofence alerts | `HIGH` | Default chime + vibration | `VISIBILITY_PUBLIC` |
| `finance_alerts_v2` | EMI, budget & salary | `DEFAULT` | Default chime | `VISIBILITY_PRIVATE` (redact ₹ amounts on lock screen) |
| `dev_github_v2` | GitHub builds & projects | `DEFAULT` | Subtle chime | `VISIBILITY_PUBLIC` |

---

## 3. Custom Local Notification Sounds

- Users pick audio files via `Intent.ACTION_OPEN_DOCUMENT` (`audio/*`) and persist the `content://` URI with `takePersistableUriPermission` **strictly in Android `SharedPreferences`**.
- **Privacy Rule:** Never upload local audio files or Android `content://` / `/storage/emulated/0/...` paths to Supabase. Backend `notification_preferences` only stores `{ soundMode: 'default' | 'silent' | 'device_custom', customSoundLabel?: string }`.
- Because Android 8+ locks a `NotificationChannel`'s sound after creation, changing a custom sound requires creating a versioned channel ID (e.g. `timer_alerts_v2_custom_<hash>`) and deleting the superseded custom channel.

---

## 4. Alarm Scheduling, Actions & Reboot Recovery

- **Permissions (`AndroidManifest.xml`):** Already declares `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`. Add `ACCESS_FINE_LOCATION` and `ACCESS_BACKGROUND_LOCATION` *only* if the user explicitly opts into automatic geofencing.
- **Pause / Resume / Start Break Actions:** Already implemented via `Timers.java` broadcast actions (`life.os.mobile.pause`, `life.os.mobile.resume`) and `openRoute(c, "/growth/timer", key, ...)`. Add a `"Start break"` broadcast handler if background break start without opening WebView is desired.
- **Reboot Recovery:** `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` already trigger `Timers.onReceive` and `Reminders.onReceive`. Ensure `GeofenceRegistrar` (when added) also re-registers active workplace geofences on boot.

---

## 5. FCM Remote Push Integration

1. Add Firebase Messaging client (or minimal HTTP/FCM token retrieval via Google Play Services) in `android/` to obtain the FCM registration token.
2. Expose a `lifeos:fcm_token` bridge command to `WebView` so the frontend calls `POST /api/v2/devices` with `{ platform: 'android', pushFcmToken }`.
3. Handle incoming FCM `data` messages in `FirebaseMessagingService`:
   - Route `deepLink` (e.g., `/work`, `/finance/transactions`, `/projects`) via `Timers.openRoute(...)`.
   - Respect `lockScreenPrivacy: 'redacted'` by hiding sensitive INR figures in lock-screen public text.
   - Check `dedupeKey` against recently shown local notifications before posting.

---

## 6. Privacy-First Geofencing Specification (Android Side)

- Use Android `GeofencingClient` (`GEOFENCE_TRANSITION_ENTER | EXIT | DWELL`) for configured `workplaces` fetched from `GET /api/v2/work/geofence`.
- **Do NOT** run continuous GPS polling or upload location breadcrumbs.
- Only send `POST /api/v2/work/geofence/events` when a `GEOFENCE_TRANSITION_ENTER`, `DWELL` (configurable e.g. 120s), or `EXIT` occurs, carrying a client `idempotencyKey`.
- If offline, queue the geofence event in `WorkManager` / local SQLite / `SharedPreferences` and flush with original `occurredAt` ISO timestamp when connectivity returns.

---

## 7. Optional Voice Wake-Word Contract

- Android does **not** allow arbitrary silent background microphone streaming in standard apps without a persistent foreground `MICROPHONE` service notification (Android 14+ `foregroundServiceType="microphone"`).
- **Recommended UX:**
  - Quick Settings Tile + Home Screen Widget mic shortcut + Android Assistant App Action (`"Hey Google, open LIFE OS"` / deep link `/voice?listen=1`).
  - Optional foreground-only wake/listen session while app is open or during user-started focus/drive mode using Android `SpeechRecognizer` (on-device `EXTRA_PREFER_OFFLINE` supported on Android 13+) -> sends transcript only to `POST /api/v2/voice/command`.

---

## 8. Vivo (FuntouchOS / OriginOS) Battery Optimization Guidance

Vivo devices aggressively kill background services and defer alarms unless guided:
- Prompt user once in Settings -> Android Setup checklist to:
  1. Set **Battery usage -> Unrestricted** (disable background power restriction for LIFE OS).
  2. Enable **Autostart** in Vivo iManager for reliable `BOOT_COMPLETED` alarm/geofence recovery.
  3. Grant **Alarms & reminders (`SCHEDULE_EXACT_ALARM`)** permission for exact Pomodoro & shift alerts.
