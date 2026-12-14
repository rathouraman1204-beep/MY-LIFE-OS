# LIFE OS V2.0 — Notification & Reminder Engine

## 1. Ownership Split: Local Android vs Server Push

| Notification Type | Owner | Reason |
| :--- | :--- | :--- |
| Pomodoro focus/break completion | **Native Android (`Timers.java` + `AlarmManager`)** | Must fire at exact second offline even when app is killed |
| Countdown / Stopwatch ongoing lock-screen timer | **Native Android (`Timers.java`)** | Chronometer notification with Pause/Resume actions |
| Daily scheduled task & habit alarms (next 24h) | **Native Android (`Reminders.java`)** | Works offline; synced via `lifeos:reminders` bridge |
| Custom phone ringtones / audio URIs | **Device-local `SharedPreferences`** | Never uploaded unless user explicitly requests cloud backup |
| Night-shift & missed checkout alerts | **Server (`cron-dispatcher` -> FCM HTTP v1)** | Triggered by server attendance/geofence state |
| GitHub Actions build failures | **Server (`webhook-github` -> FCM + Web Push)** | Real-time external webhook event |
| Important Gmail alerts (salary credit, EMI due, college deadline) | **Server (`gmail` triage -> FCM + Web Push)** | External inbox event |
| EMI due in 3 days / Subscription renewal / Budget 90% warning | **Server (`cron-dispatcher` -> FCM + Web Push)** | Cross-device financial alerts |
| Daily Briefing & Weekly Review summary | **Server (`cron-dispatcher` -> FCM + Web Push)** | Shift-aware scheduled intelligence |

**Anti-Duplication Rule:**  
Every notification carries a deterministic `dedupe_key` (e.g., `emi:${loanId}:${month}`, `timer:${token}`, `github:${deliveryId}`).  
- Native timer/reminder alerts are NOT also pushed by FCM for the same `dedupe_key`.
- Preferences (`notification_preferences`) are synced across devices so muting a category on Web mutes server pushes for Android too, while honoring Android's local lock-screen privacy & quiet hours.

---

## 2. Supported Categories (26 Categories)

`pomodoro_complete`, `break_complete`, `countdown_complete`, `study_reminder`, `revision_due`, `daily_study_target`, `coding_streak`, `work_shift`, `auto_attendance`, `missing_attendance`, `salary_credit`, `emi_reminder`, `bill_reminder`, `subscription_renewal`, `budget_warning`, `savings_target`, `habit_reminder`, `personal_care`, `sleep_reminder`, `project_deadline`, `github_build_failed`, `important_email`, `college_deadline`, `daily_briefing`, `weekly_summary`, `custom_reminder`.

---

## 3. Shift-Aware Quiet Hours & Delivery Policies

- Each category has independent config: `enabled`, `soundEnabled`, `vibrationEnabled`, `priority ('low'|'normal'|'high'|'urgent')`, `lockScreenPrivacy ('full'|'redacted'|'hidden')`, `leadMinutes`, `repeatRule`, `respectQuietHours`.
- **Shift-Aware Suppression:** If the user is on a night shift (e.g. `19:00–04:00` IST) and sleeps `05:30–13:00` (`profiles.sleep_time` / `sleep_records`), non-urgent notifications scheduled during active sleep/quiet hours are queued and delivered once the quiet window ends, unless `priority === 'urgent'` (e.g., missed checkout or critical security alert).
- **Retry & Token Hygiene:** Failed FCM/Web Push deliveries retry with exponential backoff (`1m`, `5m`, `30m`, max 3 attempts). Permanent `UNREGISTERED` / `410 Gone` responses automatically mark `user_devices.is_active = false` and clear stale push tokens.
