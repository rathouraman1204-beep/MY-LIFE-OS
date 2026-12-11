package life.os.mobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import org.json.*;

public final class Timers extends BroadcastReceiver {
  static final String ACTION = "life.os.mobile.";
  static final String ACTIVE = "timer_progress", ALERTS = "timer_alerts";
  private static final int ID = 21;

  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("timer", 0);
  }

  static JSONObject read(Context c) throws JSONException {
    return new JSONObject(prefs(c).getString("state", "{}"));
  }

  static void channels(Context c) {
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    NotificationChannel quiet =
        new NotificationChannel(ACTIVE, "Running timers", NotificationManager.IMPORTANCE_LOW);
    quiet.setSound(null, null);
    nm.createNotificationChannel(quiet);
    NotificationChannel alerts =
        new NotificationChannel(
            ALERTS, "Focus and break alerts", NotificationManager.IMPORTANCE_HIGH);
    alerts.enableVibration(true);
    nm.createNotificationChannel(alerts);
  }

  static boolean exact(Context c) {
    return Build.VERSION.SDK_INT < 31
        || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
  }

  static long due(JSONObject s) {
    return s.optLong("startedAtMs")
        + s.optLong("targetDurationMs")
        - s.optLong("pausedAccumulatedMs");
  }

  static PendingIntent signal(Context c, String action, String token) {
    Intent i = new Intent(c, Timers.class).setAction(ACTION + action);
    i.setData(Uri.fromParts("lifeos", action, token));
    return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE);
  }

  static String token(JSONObject s) {
    return s.optString("phase")
        + "-"
        + s.optString("status")
        + "-"
        + s.optLong("startedAtMs")
        + "-"
        + s.optLong("pausedAccumulatedMs")
        + "-"
        + s.optLong("targetDurationMs");
  }

  static PendingIntent open(Context c, String next) {
    Intent i =
        new Intent(c, MainActivity.class)
            .setAction(ACTION + "open")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    i.putExtra("next", next);
    return PendingIntent.getActivity(
        c,
        next == null ? 1 : 2,
        i,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  static void save(Context c, JSONObject s) throws JSONException {
    JSONObject prev = read(c);
    if (prev.toString().equals(s.toString())) return;
    c.getSystemService(AlarmManager.class).cancel(signal(c, "due", token(prev)));
    prefs(c).edit().putString("state", s.toString()).remove("delivered").apply();
    render(c, s);
  }

  static void render(Context c, JSONObject s) {
    channels(c);
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    if (!prefs(c).getBoolean("enabled", false)
        || !nm.areNotificationsEnabled()
        || "idle".equals(s.optString("status"))
        || !s.has("mode")) {
      nm.cancel(ID);
      return;
    }
    boolean timed = "pomodoro".equals(s.optString("mode"));
    boolean running = "running".equals(s.optString("status"));
    String label = timed ? ("break".equals(s.optString("phase")) ? "Break" : "Focus") : "Stopwatch";
    long now = System.currentTimeMillis();
    String key = token(s);
    if (running && timed && due(s) <= now) {
      if (key.equals(prefs(c).getString("delivered", ""))) return;
      String next = "break".equals(s.optString("phase")) ? "Start focus" : "Start break";
      Notification n =
          new Notification.Builder(c, ALERTS)
              .setSmallIcon(R.drawable.timer)
              .setContentTitle(label + " complete")
              .setContentText("Tap to return to your study timer.")
              .setContentIntent(open(c, null))
              .addAction(0, next, open(c, key))
              .setAutoCancel(true)
              .build();
      nm.cancel(ID);
      nm.notify(ID, n);
      prefs(c).edit().putString("delivered", key).apply();
      return;
    }
    if (running && timed) {
      AlarmManager am = c.getSystemService(AlarmManager.class);
      PendingIntent alarm = signal(c, "due", key);
      try {
        if (exact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due(s), alarm);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due(s), alarm);
      } catch (SecurityException revoked) {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due(s), alarm);
      }
    }
    Notification.Builder b =
        new Notification.Builder(c, ACTIVE)
            .setContentTitle(label + (running ? " timer" : " paused"))
            .setContentIntent(open(c, null))
            .setSmallIcon(R.drawable.timer)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                0, running ? "Pause" : "Resume", signal(c, running ? "pause" : "resume", key));
    if (running)
      b.setWhen(timed ? due(s) : s.optLong("startedAtMs") - s.optLong("pausedAccumulatedMs"))
          .setUsesChronometer(true)
          .setChronometerCountDown(timed)
          .setShowWhen(true);
    else b.setContentText("Resume when you’re ready.");
    nm.notify(ID, b.build());
  }

  @Override
  public void onReceive(Context c, Intent i) {
    try {
      JSONObject s = read(c);
      String action = i.getAction();
      if (action == null) return;
      if (action.startsWith(ACTION)) {
        if (i.getData() == null || !token(s).equals(i.getData().getFragment())) return;
        long now = System.currentTimeMillis();
        if (action.equals(ACTION + "pause") && "running".equals(s.optString("status"))) {
          if ("pomodoro".equals(s.optString("mode")) && due(s) <= now) {
            render(c, s);
            return;
          }
          s.put(
              "pausedAccumulatedMs",
              s.optLong("pausedAccumulatedMs") + Math.max(0, now - s.optLong("startedAtMs")));
          s.put("startedAtMs", JSONObject.NULL).put("status", "paused");
        } else if (action.equals(ACTION + "resume") && "paused".equals(s.optString("status"))) {
          s.put("startedAtMs", now).put("status", "running");
        } else {
          render(c, s);
          return;
        }
        save(c, s);
        c.sendBroadcast(new Intent(ACTION + "changed").setPackage(c.getPackageName()));
      } else render(c, s);
    } catch (JSONException invalid) {
      android.util.Log.w("LifeOs", "Invalid timer state", invalid);
    }
  }
}
