package life.os.mobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import org.json.*;

public final class Reminders extends BroadcastReceiver {
  private static final String ACTION_FIRE = "life.os.mobile.REMINDER_FIRE";
  private static final int BASE_NOTIFY_ID = 400;

  private static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("reminders", 0);
  }

  private static PendingIntent alarmIntent(Context c, int index, String id, String title, String body, String route) {
    Intent i = new Intent(c, Reminders.class)
        .setAction(ACTION_FIRE)
        .setData(Uri.fromParts("lifeos", "reminder", id));
    i.putExtra("notifyId", BASE_NOTIFY_ID + index);
    i.putExtra("title", title);
    i.putExtra("body", body);
    i.putExtra("route", route);
    return PendingIntent.getBroadcast(
        c,
        BASE_NOTIFY_ID + index,
        i,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  static void saveAndSchedule(Context c, JSONArray items) {
    AlarmManager am = c.getSystemService(AlarmManager.class);
    // Cancel up to 16 previous slots
    try {
      JSONArray prev = new JSONArray(prefs(c).getString("items", "[]"));
      for (int i = 0; i < prev.length() && i < 16; i++) {
        JSONObject item = prev.getJSONObject(i);
        am.cancel(
            alarmIntent(
                c,
                i,
                item.optString("id"),
                item.optString("title"),
                item.optString("body"),
                item.optString("route", "/planning/daily")));
      }
    } catch (JSONException ignored) {
    }

    prefs(c).edit().putString("items", items.toString()).apply();
    scheduleStored(c);
  }

  static void scheduleStored(Context c) {
    if (!Timers.prefs(c).getBoolean("enabled", false)) return;
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    if (!nm.areNotificationsEnabled()) return;

    AlarmManager am = c.getSystemService(AlarmManager.class);
    long now = System.currentTimeMillis();
    try {
      JSONArray items = new JSONArray(prefs(c).getString("items", "[]"));
      for (int i = 0; i < items.length() && i < 16; i++) {
        JSONObject item = items.getJSONObject(i);
        long triggerAt = item.optLong("triggerAtMs", 0L);
        if (triggerAt <= now) continue;
        PendingIntent pi =
            alarmIntent(
                c,
                i,
                item.optString("id"),
                item.optString("title", "LIFE OS Reminder"),
                item.optString("body", "Tap to open"),
                item.optString("route", "/planning/daily"));
        try {
          if (Timers.exact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
          else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        } catch (SecurityException revoked) {
          am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        }
      }
    } catch (JSONException ignored) {
    }
  }

  @Override
  public void onReceive(Context c, Intent i) {
    String action = i.getAction();
    if (ACTION_FIRE.equals(action)) {
      if (!Timers.prefs(c).getBoolean("enabled", false)) return;
      Timers.channels(c);
      NotificationManager nm = c.getSystemService(NotificationManager.class);
      if (!nm.areNotificationsEnabled()) return;

      int notifyId = i.getIntExtra("notifyId", BASE_NOTIFY_ID);
      String title = i.getStringExtra("title");
      String body = i.getStringExtra("body");
      String route = i.getStringExtra("route");
      if (route == null || !route.startsWith("/")) route = "/planning/daily";

      Notification n =
          new Notification.Builder(c, Timers.REMINDERS)
              .setSmallIcon(R.drawable.timer)
              .setContentTitle(title != null ? title : "LIFE OS Reminder")
              .setContentText(body != null ? body : "Scheduled activity")
              .setCategory(Notification.CATEGORY_REMINDER)
              .setVisibility(Notification.VISIBILITY_PRIVATE)
              .setContentIntent(Timers.openRoute(c, route, null, notifyId))
              .setAutoCancel(true)
              .build();
      nm.notify(notifyId, n);
      Timers.wakeLockScreen(c);
    } else {
      scheduleStored(c);
    }
  }
}
