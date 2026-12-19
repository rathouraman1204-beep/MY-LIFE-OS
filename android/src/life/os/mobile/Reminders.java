package life.os.mobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import org.json.*;

/** Keep one system alarm armed, then advance the queue even if the WebView is closed. */
public final class Reminders extends BroadcastReceiver {
  private static final String FIRE = "life.os.mobile.REMINDER_FIRE";
  private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("reminders",0); }
  private static PendingIntent alarm(Context c) {
    return PendingIntent.getBroadcast(c,399,new Intent(c,Reminders.class).setAction(FIRE),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }
  static void cancel(Context c) { c.getSystemService(AlarmManager.class).cancel(alarm(c)); }

  // Remove Preview 4's indexed alarms once, retaining any pending entries on upgrade.
  private static void migrate(Context c) {
    if (prefs(c).getBoolean("queue",false)) return;
    try {
      JSONArray previous = new JSONArray(prefs(c).getString("items","[]"));
      for (int i=0; i<previous.length() && i<16; i++) {
        Intent intent = new Intent(c,Reminders.class).setAction(FIRE)
            .setData(Uri.fromParts("lifeos","reminder",previous.getJSONObject(i).optString("id")));
        PendingIntent old = PendingIntent.getBroadcast(c,400+i,intent,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (old!=null) c.getSystemService(AlarmManager.class).cancel(old);
      }
    } catch (JSONException ignored) {}
    prefs(c).edit().putBoolean("queue",true).apply();
  }

  static void saveAndSchedule(Context c, JSONArray items) {
    migrate(c);
    prefs(c).edit().putString("items",items.toString()).apply();
    scheduleStored(c);
  }

  static void scheduleStored(Context c) { advance(c,false); }

  private static void advance(Context c, boolean deliver) {
    migrate(c);
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    if (!Timers.prefs(c).getBoolean("enabled",false) || !nm.areNotificationsEnabled()) {
      cancel(c);
      return;
    }
    long now=System.currentTimeMillis(), earliest=Long.MAX_VALUE;
    JSONArray remaining=new JSONArray();
    boolean shown=false;
    try {
      JSONArray items=new JSONArray(prefs(c).getString("items","[]"));
      for (int i=0; i<items.length(); i++) {
        JSONObject item=items.optJSONObject(i);
        if (item==null) continue;
        long due=item.optLong("triggerAtMs",0);
        if (due<=now && deliver && now-due<3600000L) {
          show(c,nm,item);
          shown=true;
        }
        long next=ReminderClock.next(due,item.optInt("repeatDays"),now);
        if (next>now) {
          if (next!=due) item.put("triggerAtMs",next);
          earliest=Math.min(earliest,next);
          remaining.put(item);
        }
      }
      prefs(c).edit().putString("items",remaining.toString()).apply();
    } catch (JSONException ignored) { return; }
    if (shown) Timers.wakeLockScreen(c);
    if (earliest==Long.MAX_VALUE) { cancel(c); return; }
    AlarmManager am=c.getSystemService(AlarmManager.class);
    PendingIntent pi=alarm(c);
    try {
      if (Timers.exact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,earliest,pi);
      else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,earliest,pi);
    } catch (SecurityException revoked) {
      am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,earliest,pi);
    }
  }

  private static void show(Context c,NotificationManager nm,JSONObject item) {
    String id=item.optString("id");
    String route=id.startsWith("habit-")?"/growth/habits":"/planning/daily";
    Notification n=new Notification.Builder(c,Timers.REMINDERS)
        .setSmallIcon(R.drawable.timer)
        .setContentTitle(item.optString("title","Life OS"))
        .setContentText(item.optString("body","Scheduled activity"))
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setCategory(Notification.CATEGORY_REMINDER)
        .setContentIntent(Timers.openRoute(c,route,null,route.equals("/growth/habits")?398:397))
        .setAutoCancel(true).build();
    nm.notify(id,400,n);
  }

  @Override public void onReceive(Context c,Intent i) {
    Timers.channels(c);
    advance(c,FIRE.equals(i.getAction()));
  }
}
