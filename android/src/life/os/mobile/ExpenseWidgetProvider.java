package life.os.mobile;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.widget.RemoteViews;
import org.json.*;

public final class ExpenseWidgetProvider extends AppWidgetProvider {
  static void refreshFigures(Context c,JSONObject fields) {
    if (fields==null) return;
    SharedPreferences preferences = TodoWidgetProvider.prefs(c);
    try {
      JSONObject snapshot = new JSONObject(preferences.getString("snapshot","{}"));
      for (String key : new String[]{"todayExpenseText","monthExpenseText","budgetRemainingText","recentExpenseText"})
        snapshot.put(key, fields.getString(key));
      preferences.edit().putString("snapshot",snapshot.toString()).apply();
      updateAll(c);
    } catch (JSONException ignored) {}
  }

  private static PendingIntent editor(Context c,String category,int id) {
    Intent launch = new Intent(c,AssistActivity.class).setAction(AssistActivity.EDIT + category)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    return PendingIntent.getActivity(c,id,launch,PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  static void updateAll(Context c) {
    AppWidgetManager mgr = AppWidgetManager.getInstance(c);
    int[] ids = mgr.getAppWidgetIds(new ComponentName(c, ExpenseWidgetProvider.class));
    if (ids.length > 0) render(c, mgr, ids);
  }

  static void render(Context c, AppWidgetManager mgr, int[] widgetIds) {
    JSONObject snapshot;
    try {
      snapshot = new JSONObject(TodoWidgetProvider.prefs(c).getString("snapshot", "{}"));
    } catch (JSONException e) {
      snapshot = new JSONObject();
    }

    String todayText = snapshot.optString("todayExpenseText", "₹0");
    String monthText = snapshot.optString("monthExpenseText", "₹0");
    String budgetText = snapshot.optString("budgetRemainingText", "—");
    String recentText = snapshot.optString("recentExpenseText", "Tap a preset below to log fast");

    for (int appWidgetId : widgetIds) {
      RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_expense);
      views.setTextViewText(R.id.expense_today_value, todayText);
      views.setTextViewText(R.id.expense_month_value, monthText);
      views.setTextViewText(R.id.expense_budget_value, budgetText);
      views.setTextViewText(R.id.expense_recent_text, recentText);

      views.setOnClickPendingIntent(
          R.id.expense_widget_root, Timers.openRoute(c, "/finance/transactions", null, 340));
      views.setOnClickPendingIntent(
          R.id.expense_add_btn, editor(c,"Other",341));
      views.setOnClickPendingIntent(
          R.id.expense_btn_food, editor(c,"Food",342));
      views.setOnClickPendingIntent(
          R.id.expense_btn_petrol, editor(c,"Petrol",343));
      views.setOnClickPendingIntent(
          R.id.expense_btn_other, editor(c,"Other",344));

      mgr.updateAppWidget(appWidgetId, views);
    }
  }

  @Override
  public void onUpdate(Context c, AppWidgetManager mgr, int[] widgetIds) {
    render(c, mgr, widgetIds);
  }
}
