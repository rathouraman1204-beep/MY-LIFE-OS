package life.os.mobile.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import life.os.mobile.MainActivity
import life.os.mobile.R
import life.os.mobile.core.common.Money

object WidgetSnapshot {
    private const val PREFS = "life_os_v3_widget"

    fun write(
        context: Context,
        date: String,
        openTasks: Int,
        titles: List<String>,
        spentMinor: Long,
        currency: String,
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("date", date)
            .putInt("openTasks", openTasks)
            .putString("titles", titles.joinToString("\n"))
            .putLong("spentMinor", spentMinor)
            .putString("currency", currency)
            .apply()
        refresh(context)
    }

    fun writeTimer(context: Context, status: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("timerStatus", status).apply()
        refresh(context)
    }

    fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java)).forEach { update(context, manager, it) }
        manager.getAppWidgetIds(ComponentName(context, TodoWidgetProvider::class.java)).forEach { update(context, manager, it) }
        manager.getAppWidgetIds(ComponentName(context, ExpenseWidgetProvider::class.java)).forEach { updateExpense(context, manager, it) }
        manager.getAppWidgetIds(ComponentName(context, TimerWidgetProvider::class.java)).forEach { updateTimer(context, manager, it) }
    }

    fun updateExpense(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val views = android.widget.RemoteViews(context.packageName, R.layout.widget_today)
        val spent = Money.format(prefs.getLong("spentMinor", 0), prefs.getString("currency", "INR") ?: "INR")
        views.setTextViewText(R.id.widget_title, "LIFE OS · Spent today")
        views.setTextViewText(R.id.widget_meta, prefs.getString("date", "").orEmpty())
        views.setTextViewText(R.id.widget_tasks, spent)
        bindLaunch(context, views)
        manager.updateAppWidget(widgetId, views)
    }

    fun updateTimer(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val views = android.widget.RemoteViews(context.packageName, R.layout.widget_today)
        views.setTextViewText(R.id.widget_title, "LIFE OS · Focus")
        views.setTextViewText(R.id.widget_meta, "Open the app to start, pause, or stop")
        views.setTextViewText(R.id.widget_tasks, prefs.getString("timerStatus", "idle") ?: "idle")
        bindLaunch(context, views)
        manager.updateAppWidget(widgetId, views)
    }

    private fun bindLaunch(context: Context, views: android.widget.RemoteViews) {
        val launch = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, launch)
    }

    fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val views = RemoteViews(context.packageName, R.layout.widget_today)
        val open = prefs.getInt("openTasks", 0)
        val titles = prefs.getString("titles", "").orEmpty().lines().filter { it.isNotBlank() }
        val spent = Money.format(prefs.getLong("spentMinor", 0), prefs.getString("currency", "INR") ?: "INR")
        views.setTextViewText(R.id.widget_title, "LIFE OS · Today")
        views.setTextViewText(R.id.widget_meta, "$open open · $spent spent")
        views.setTextViewText(
            R.id.widget_tasks,
            if (titles.isEmpty()) "No open tasks. Tap to add one." else titles.joinToString("\n") { "• $it" },
        )
        val launch = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, launch)
        manager.updateAppWidget(widgetId, views)
    }
}
