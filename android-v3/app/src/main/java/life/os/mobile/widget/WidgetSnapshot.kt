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

    fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
        if (ids.isEmpty()) return
        ids.forEach { update(context, manager, it) }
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
