package life.os.mobile;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import org.json.*;

public final class TimerWidgetProvider extends AppWidgetProvider {
  static ComponentName component(Context c) {
    return new ComponentName(c, TimerWidgetProvider.class);
  }

  static boolean hasWidgets(Context c) {
    return AppWidgetManager.getInstance(c).getAppWidgetIds(component(c)).length > 0;
  }

  @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
    try {
      Timers.render(c, Timers.read(c));
    } catch (JSONException invalid) {
      android.util.Log.w("LifeOS", "Unable to read timer");
    }
  }

  static void update(Context c, JSONObject state, TimerClock clock) {
    AppWidgetManager manager = AppWidgetManager.getInstance(c);
    RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_timer);
    String key = Timers.token(state);
    String status = clock.finished ? "Complete" : clock.idle ? "Ready" : clock.running ? "Running" : "Paused";
    views.setTextViewText(R.id.timer_heading, clock.label + "  ·  " + status);
    boolean live = clock.running && !clock.finished;
    views.setViewVisibility(R.id.timer_live, live ? View.VISIBLE : View.GONE);
    views.setViewVisibility(R.id.timer_static, live ? View.GONE : View.VISIBLE);
    views.setTextViewText(R.id.timer_static, clock.formatted());
    views.setChronometerCountDown(R.id.timer_live, clock.timed);
    views.setChronometer(R.id.timer_live, SystemClock.elapsedRealtime() +
        (clock.timed ? clock.shown : -clock.elapsed), null, live);
    views.setOnClickPendingIntent(R.id.timer_root, Timers.open(c,null));
    String button = clock.idle ? "Start" : clock.running ? "Pause" : "Resume";
    PendingIntent tap;
    if (clock.finished) {
      button = "break".equals(state.optString("phase")) ? "Start focus" : "Start break";
      tap = Timers.open(c, key);
    } else {
      tap = Timers.signal(c, clock.idle ? "start" : clock.running ? "pause" : "resume", key);
    }
    views.setTextViewText(R.id.timer_toggle, button);
    views.setOnClickPendingIntent(R.id.timer_toggle, tap);
    views.setTextViewText(R.id.timer_extra, clock.canExtend ? "+5 min" : "Open");
    views.setOnClickPendingIntent(R.id.timer_extra,
        clock.canExtend ? Timers.signal(c, "extend", key) : Timers.open(c, null));
    manager.updateAppWidget(component(c), views);
  }
}
