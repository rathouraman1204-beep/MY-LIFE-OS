package life.os.mobile;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;
import org.json.*;

public final class TodoWidgetProvider extends AppWidgetProvider {
  static final String ACTION_TOGGLE_TODO = "life.os.mobile.WIDGET_TOGGLE_TODO";

  private static final int[] ROW_IDS = {
    R.id.todo_row_0, R.id.todo_row_1, R.id.todo_row_2, R.id.todo_row_3, R.id.todo_row_4
  };
  private static final int[] DOT_IDS = {
    R.id.todo_dot_0, R.id.todo_dot_1, R.id.todo_dot_2, R.id.todo_dot_3, R.id.todo_dot_4
  };
  private static final int[] TITLE_IDS = {
    R.id.todo_title_0, R.id.todo_title_1, R.id.todo_title_2, R.id.todo_title_3, R.id.todo_title_4
  };
  private static final int[] TIME_IDS = {
    R.id.todo_time_0, R.id.todo_time_1, R.id.todo_time_2, R.id.todo_time_3, R.id.todo_time_4
  };

  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("widgets", 0);
  }

  static void updateAll(Context c) {
    AppWidgetManager mgr = AppWidgetManager.getInstance(c);
    int[] ids = mgr.getAppWidgetIds(new ComponentName(c, TodoWidgetProvider.class));
    if (ids.length > 0) render(c, mgr, ids);
  }

  static void render(Context c, AppWidgetManager mgr, int[] widgetIds) {
    JSONObject snapshot;
    try {
      snapshot = new JSONObject(prefs(c).getString("snapshot", "{}"));
    } catch (JSONException e) {
      snapshot = new JSONObject();
    }

    JSONArray todos = snapshot.optJSONArray("todos");
    if (todos == null) todos = new JSONArray();

    int remaining = 0;
    for (int i = 0; i < todos.length(); i++) {
      JSONObject t = todos.optJSONObject(i);
      if (t != null && !t.optBoolean("done")) remaining++;
    }

    for (int appWidgetId : widgetIds) {
      RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_todo);
      views.setTextViewText(R.id.todo_remaining_badge, remaining + " left");
      views.setOnClickPendingIntent(
          R.id.todo_header_title, Timers.openRoute(c, "/planning/daily", null, 301));
      views.setOnClickPendingIntent(
          R.id.todo_add_btn, Timers.openRoute(c, "/planning/daily?new=1", null, 302));

      if (todos.length() == 0) {
        views.setViewVisibility(R.id.todo_empty, View.VISIBLE);
        views.setOnClickPendingIntent(
            R.id.todo_empty, Timers.openRoute(c, "/planning/daily?new=1", null, 303));
      } else {
        views.setViewVisibility(R.id.todo_empty, View.GONE);
      }

      for (int i = 0; i < ROW_IDS.length; i++) {
        JSONObject item = i < todos.length() ? todos.optJSONObject(i) : null;
        if (item == null) {
          views.setViewVisibility(ROW_IDS[i], View.GONE);
          continue;
        }
        views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
        String id = item.optString("id");
        String title = item.optString("title", "Task");
        String time = item.optString("time", "");
        boolean done = item.optBoolean("done", false);

        views.setTextViewText(DOT_IDS[i], done ? "✓" : "○");
        views.setTextColor(DOT_IDS[i], Color.parseColor(done ? "#98CDB0" : "#C4AAF2"));
        views.setTextViewText(TITLE_IDS[i], title);
        views.setTextColor(TITLE_IDS[i], Color.parseColor(done ? "#8E8494" : "#F7F2EE"));
        views.setTextViewText(TIME_IDS[i], time);
        views.setViewVisibility(TIME_IDS[i], time.isEmpty() ? View.GONE : View.VISIBLE);

        Intent toggleIntent = new Intent(c, TodoWidgetProvider.class)
            .setAction(ACTION_TOGGLE_TODO)
            .setData(Uri.fromParts("lifeos", "toggle", id));
        toggleIntent.putExtra("taskId", id);
        PendingIntent pi = PendingIntent.getBroadcast(
            c, 310 + i, toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(ROW_IDS[i], pi);
      }

      mgr.updateAppWidget(appWidgetId, views);
    }
  }

  @Override
  public void onUpdate(Context c, AppWidgetManager mgr, int[] widgetIds) {
    render(c, mgr, widgetIds);
  }

  @Override
  public void onReceive(Context c, Intent i) {
    super.onReceive(c, i);
    if (!ACTION_TOGGLE_TODO.equals(i.getAction())) return;
    String taskId = i.getStringExtra("taskId");
    if (taskId == null || taskId.isEmpty()) return;

    try {
      SharedPreferences sp = prefs(c);
      JSONObject snapshot = new JSONObject(sp.getString("snapshot", "{}"));
      JSONArray todos = snapshot.optJSONArray("todos");
      if (todos == null) return;

      boolean newDone = false;
      for (int idx = 0; idx < todos.length(); idx++) {
        JSONObject item = todos.optJSONObject(idx);
        if (item != null && taskId.equals(item.optString("id"))) {
          newDone = !item.optBoolean("done", false);
          item.put("done", newDone);
          break;
        }
      }

      JSONArray toggles = new JSONArray(sp.getString("pendingToggles", "[]"));
      JSONObject toggleEntry = new JSONObject()
          .put("taskId", taskId)
          .put("done", newDone)
          .put("updatedAt", System.currentTimeMillis());
      toggles.put(toggleEntry);

      sp.edit()
          .putString("snapshot", snapshot.toString())
          .putString("pendingToggles", toggles.toString())
          .apply();

      updateAll(c);
      c.sendBroadcast(new Intent(Timers.ACTION + "changed").setPackage(c.getPackageName()));
    } catch (JSONException ignored) {
    }
  }
}
