package life.os.mobile.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import life.os.mobile.MainActivity
import life.os.mobile.R
import life.os.mobile.core.common.*
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.database.*
import life.os.mobile.core.navigation.Routes
import java.time.LocalDate
import java.util.concurrent.TimeUnit

enum class WidgetKind(val provider: Class<*>, val auto: Int, val light: Int, val dark: Int) {
    Today(TodayWidgetProvider::class.java, R.layout.widget_today, R.layout.widget_today_light, R.layout.widget_today_dark),
    Expense(ExpenseWidgetProvider::class.java, R.layout.widget_expense, R.layout.widget_expense_light, R.layout.widget_expense_dark),
    Focus(TimerWidgetProvider::class.java, R.layout.widget_focus, R.layout.widget_focus_light, R.layout.widget_focus_dark),
    Tasks(TodoWidgetProvider::class.java, R.layout.widget_tasks, R.layout.widget_tasks_light, R.layout.widget_tasks_dark),
}

/** Everything the widgets show, read straight from the database. */
data class WidgetData(
    val today: String,
    val timezone: String,
    val theme: String,
    val currency: String,
    val tasks: List<TaskEntity>,
    val spentToday: Long,
    val spentMonth: Long,
    val budget: BudgetSummary?,
    val focusMinutes: Int,
    val focusTarget: Int,
    val timer: ActiveTimerEntity?,
    val subject: String?,
    val now: Long,
) {
    val status get() = timer?.status ?: "idle"
    val countdown get() = timer != null && timer.mode == "pomodoro" && timer.targetDurationMs > 0
    val elapsed get() = DailyLogic.timerElapsed(timer, now)
    val remaining get() = ((timer?.targetDurationMs ?: 0) - elapsed).coerceAtLeast(0)
    fun money(v: Long) = Money.format(v, currency)

    companion object {
        suspend fun load(db: LifeOsDatabase, now: Long = System.currentTimeMillis()): WidgetData {
            val prefs = db.preferences().get()
            val zone = prefs?.timezone ?: "Asia/Kolkata"
            val today = LifeOsTime.todayIso(zone)
            val month = today.take(7)
            val tx = db.transactions().all()
            val timer = db.study().getTimer()
            return WidgetData(
                today, zone, prefs?.theme ?: "system", prefs?.currency ?: "INR",
                db.tasks().all().filter { it.date == today }.sortedWith(
                    compareBy<TaskEntity>({ it.status == "done" }, { it.startTime ?: "99" }, { listOf("high", "medium", "low").indexOf(it.priority) })),
                DailyLogic.spentOn(tx, today),
                FinanceMath.monthlyCashFlow(tx, month).expenseMinor,
                DailyLogic.budgetSummary(FinanceMath.budgetStatuses(db.financeExtra().allBudgets(), tx, month, today)),
                db.study().allSessions().filter { DailyLogic.sessionDate(it, zone) == today }.sumOf { it.durationMinutes },
                prefs?.dailyStudyTargetMinutes ?: 0,
                timer,
                timer?.subjectId?.let { id -> db.growthExtra().allSubjects().find { it.id == id }?.name },
                now,
            )
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun database(): LifeOsDatabase
    fun repository(): LifeOsRepository
}

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val renderLock = Mutex()
    private val actionLock = Mutex()
    private val tables = arrayOf("preferences", "transactions", "budgets", "tasks", "study_sessions", "active_timer", "subjects")

    /** Lets tests supply an in-memory database. */
    @Volatile var override: Pair<LifeOsDatabase, LifeOsRepository>? = null

    private fun deps(context: Context): Pair<LifeOsDatabase, LifeOsRepository> = override
        ?: EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).let { it.database() to it.repository() }

    internal fun database(context: Context): LifeOsDatabase = deps(context).first

    internal fun repository(context: Context): LifeOsRepository = deps(context).second

    /** Restores the focus alarm and notification outside of a broadcast. */
    fun restoreFocus(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { val (db, repo) = deps(app); life.os.mobile.core.work.FocusAlarms.restore(app, db, repo) } }
    }

    private fun placed(context: Context): Map<WidgetKind, IntArray> {
        val manager = AppWidgetManager.getInstance(context) ?: return emptyMap()
        return WidgetKind.entries.associateWith { manager.getAppWidgetIds(ComponentName(context, it.provider)) }.filterValues { it.isNotEmpty() }
    }

    /** Redraws widgets whenever a table they read changes, whichever screen made the change. */
    fun observe(context: Context, db: LifeOsDatabase) {
        val changes = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        scope.launch {
            db.invalidationTracker.addObserver(object : androidx.room.InvalidationTracker.Observer(tables) {
                override fun onInvalidated(tables: Set<String>) { changes.trySend(Unit) }
            })
            for (change in changes) {
                kotlinx.coroutines.delay(250)
                changes.tryReceive()
                runCatching { refresh(context, db) }
            }
        }
    }

    suspend fun refresh(context: Context, db: LifeOsDatabase, fromWorker: Boolean = false) {
        if (placed(context).isEmpty()) return
        // Saving an ended countdown refreshes again, so do it before taking the lock.
        val t = db.study().getTimer()
        if (t != null && t.status == "running" && t.mode == "pomodoro" && t.targetDurationMs > 0 &&
            DailyLogic.timerElapsed(t, System.currentTimeMillis()) >= t.targetDurationMs) {
            deps(context).second.stopTimer(LifeOsTime.todayIso(db.preferences().get()?.timezone ?: "Asia/Kolkata"))
        }
        render(context, db, fromWorker)
    }

    private suspend fun render(context: Context, db: LifeOsDatabase, fromWorker: Boolean) = renderLock.withLock {
        val placed = placed(context)
        if (placed.isEmpty()) return@withLock
        val manager = AppWidgetManager.getInstance(context)
        val data = WidgetData.load(db)
        placed.forEach { (kind, ids) ->
            ids.forEach { id ->
                val height = manager.getAppWidgetOptions(id)?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
                manager.updateAppWidget(id, render(context, kind, data, height))
            }
        }
        schedule(context, data, if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE)
    }

    /** Wakes up when a countdown ends or the day changes. */
    private fun schedule(context: Context, d: WidgetData, policy: ExistingWorkPolicy) = runCatching {
        val midnight = LocalDate.parse(d.today).plusDays(1).atStartOfDay(LifeOsTime.zone(d.timezone)).toInstant().toEpochMilli() - d.now
        val wait = if (d.status == "running" && d.countdown) minOf(d.remaining, midnight) else midnight
        WorkManager.getInstance(context).enqueueUniqueWork("amax-widget-refresh", policy,
            OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(wait.coerceAtLeast(0) + 1000, TimeUnit.MILLISECONDS).build())
    }

    internal fun background(receiver: BroadcastReceiver, context: Context, block: suspend (LifeOsDatabase, LifeOsRepository) -> Unit) {
        val result = receiver.goAsync()
        val app = context.applicationContext
        scope.launch {
            try {
                val (db, repo) = deps(app)
                db.ensureInitialized()
                block(db, repo)
                refresh(app, db)
            } catch (e: Exception) {
                android.util.Log.w("Widgets", "Widget update failed", e)
            } finally {
                result?.finish()
            }
        }
    }

    suspend fun perform(db: LifeOsDatabase, repo: LifeOsRepository, action: String, taskId: String?) = actionLock.withLock {
        val today = LifeOsTime.todayIso(db.preferences().get()?.timezone ?: "Asia/Kolkata")
        when (action) {
            START -> repo.startTimer()
            PAUSE -> repo.pauseTimer()
            STOP -> repo.stopTimer(today)
            // Explicit states, so a double tap can't undo itself.
            DONE, UNDO -> taskId?.let { db.tasks().get(it) }?.let { t ->
                if ((t.status == "done") != (action == DONE)) repo.toggleTask(t)
            }
        }
    }

    const val START = "start"
    const val PAUSE = "pause"
    const val STOP = "stop"
    const val DONE = "done"
    const val UNDO = "undo"

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun openIntent(context: Context, route: String): Intent = Intent(context, MainActivity::class.java)
        .setData(Uri.parse("amax://open/$route"))
        .putExtra(MainActivity.EXTRA_ROUTE, route)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun open(context: Context, route: String) = PendingIntent.getActivity(context, route.hashCode(), openIntent(context, route), FLAGS)

    private fun quick(context: Context, route: String) = PendingIntent.getActivity(context, route.hashCode(),
        Intent(context, QuickAddActivity::class.java).setData(Uri.parse("amax://quick/$route")).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK), FLAGS)

    internal fun act(context: Context, action: String, taskId: String = "") = PendingIntent.getBroadcast(context, action.hashCode(),
        Intent(context, WidgetActionReceiver::class.java).setAction(action).setData(Uri.fromParts("amax-widget", "$action/$taskId", null))
            .putExtra("task", taskId), FLAGS)

    private val rows = listOf(
        intArrayOf(R.id.w_row0, R.id.w_c0, R.id.w_r0, R.id.w_o0, R.id.w_t0, R.id.w_m0),
        intArrayOf(R.id.w_row1, R.id.w_c1, R.id.w_r1, R.id.w_o1, R.id.w_t1, R.id.w_m1),
        intArrayOf(R.id.w_row2, R.id.w_c2, R.id.w_r2, R.id.w_o2, R.id.w_t2, R.id.w_m2),
        intArrayOf(R.id.w_row3, R.id.w_c3, R.id.w_r3, R.id.w_o3, R.id.w_t3, R.id.w_m3),
        intArrayOf(R.id.w_row4, R.id.w_c4, R.id.w_r4, R.id.w_o4, R.id.w_t4, R.id.w_m4),
        intArrayOf(R.id.w_row5, R.id.w_c5, R.id.w_r5, R.id.w_o5, R.id.w_t5, R.id.w_m5),
    )

    fun render(context: Context, kind: WidgetKind, d: WidgetData, heightDp: Int = 0): RemoteViews {
        val layout = when (d.theme) { "system" -> kind.auto; "light" -> kind.light; else -> kind.dark }
        val v = RemoteViews(context.packageName, layout)
        fun show(id: Int, on: Boolean) = v.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
        fun text(id: Int, s: CharSequence) = v.setTextViewText(id, s)
        val done = d.tasks.count { it.status == "done" }
        val progress = "$done/${d.tasks.size}"
        when (kind) {
            WidgetKind.Today -> {
                text(R.id.w_title, "Today")
                text(R.id.w_sub, Labels.dayDate(d.today))
                text(R.id.w_s1_v, d.money(d.spentToday))
                text(R.id.w_s2_v, progress)
                text(R.id.w_s3_v, when (d.status) { "running" -> "Live"; "paused" -> "Paused"; else -> Labels.duration(d.focusMinutes) })
                val next = d.tasks.firstOrNull { it.status != "done" }
                text(R.id.w_next, when {
                    next != null -> "Next: " + (next.startTime?.let { "${Labels.time(it)} · " } ?: "") + next.title
                    d.tasks.isNotEmpty() -> "All tasks done for today"
                    else -> "No tasks today. Tap to add one."
                })
                v.setOnClickPendingIntent(R.id.w_root, open(context, "today"))
                v.setOnClickPendingIntent(R.id.w_add, quick(context, Routes.QuickExpense))
                v.setOnClickPendingIntent(R.id.w_s1, open(context, "money"))
                v.setOnClickPendingIntent(R.id.w_s2, open(context, Routes.Planner))
                v.setOnClickPendingIntent(R.id.w_s3, open(context, Routes.Focus))
                v.setOnClickPendingIntent(R.id.w_next, if (d.tasks.isEmpty()) quick(context, Routes.AddTask) else open(context, Routes.Planner))
            }
            WidgetKind.Expense -> {
                text(R.id.w_amount, d.money(d.spentToday))
                val b = d.budget
                text(R.id.w_sub, when {
                    b == null -> "${d.money(d.spentMonth)} this month"
                    b.remainingMinor < 0 -> "${d.money(-b.remainingMinor)} over budget"
                    else -> "${d.money(b.remainingMinor)} left in budget"
                })
                show(R.id.w_bar, b != null)
                if (b != null) v.setProgressBar(R.id.w_bar, 100, (b.fraction * 100).toInt().coerceIn(0, 100), false)
                v.setOnClickPendingIntent(R.id.w_root, open(context, Routes.Transactions))
                v.setOnClickPendingIntent(R.id.w_add, quick(context, Routes.QuickExpense))
            }
            WidgetKind.Focus -> {
                val running = d.status == "running"
                val idle = d.status == "idle"
                text(R.id.w_title, d.subject?.let { "Focus · $it" } ?: "Focus")
                show(R.id.w_clock, running)
                show(R.id.w_time, !running)
                if (running) {
                    val base = SystemClock.elapsedRealtime() + if (d.countdown) d.remaining else -d.elapsed
                    v.setChronometerCountDown(R.id.w_clock, d.countdown)
                    v.setChronometer(R.id.w_clock, base, null, true)
                } else {
                    v.setChronometer(R.id.w_clock, SystemClock.elapsedRealtime(), null, false)
                    text(R.id.w_time, Labels.timer(if (d.countdown) d.remaining + 999 else d.elapsed))
                }
                val logged = if (d.focusTarget > 0) "${Labels.duration(d.focusMinutes)} of ${Labels.duration(d.focusTarget)} today" else "${Labels.duration(d.focusMinutes)} today"
                text(R.id.w_sub, when (d.status) { "running" -> "In progress"; "paused" -> "Paused"; else -> logged })
                text(R.id.w_main_label, when (d.status) { "running" -> "Pause"; "paused" -> "Resume"; else -> "Start" })
                v.setImageViewResource(R.id.w_main_icon, if (running) R.drawable.wi_pause else R.drawable.wi_play)
                v.setOnClickPendingIntent(R.id.w_main, act(context, if (running) PAUSE else START))
                show(R.id.w_stop, !idle)
                v.setOnClickPendingIntent(R.id.w_stop, act(context, STOP))
                v.setOnClickPendingIntent(R.id.w_root, open(context, Routes.Focus))
            }
            WidgetKind.Tasks -> {
                text(R.id.w_sub, if (d.tasks.isEmpty()) Labels.dayDate(d.today) else "$done of ${d.tasks.size} done")
                val scale = context.resources.configuration.fontScale.coerceAtLeast(1f)
                val rowH = if (scale > 1.3f) maxOf(46, (22 * scale).toInt()) else maxOf(46, (36 * scale).toInt())
                val room = if (heightDp > 0) heightDp - 80 else 200
                var fit = (room / rowH).coerceIn(1, rows.size)
                if (d.tasks.size > fit && fit > 1 && room - fit * rowH < 20) fit--
                val shown = d.tasks.take(fit)
                rows.forEachIndexed { i, r ->
                    val t = shown.getOrNull(i)
                    show(r[0], t != null)
                    if (t == null) return@forEachIndexed
                    val isDone = t.status == "done"
                    v.setImageViewResource(r[2], if (isDone) R.drawable.wt_done else when (d.theme) { "system" -> R.drawable.w_ring; "light" -> R.drawable.wl_ring; else -> R.drawable.wd_ring })
                    v.setContentDescription(r[1], (if (isDone) "Mark not done: " else "Mark done: ") + t.title)
                    v.setOnClickPendingIntent(r[1], act(context, if (isDone) UNDO else DONE, t.id))
                    text(r[4], if (isDone) SpannableString(t.title).apply { setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } else t.title)
                    text(r[5], if (scale > 1.3f) "" else Labels.timeRange(t.startTime, t.endTime) ?: t.category)
                    show(r[5], scale <= 1.3f)
                    v.setOnClickPendingIntent(r[3], open(context, Routes.Planner))
                }
                val more = d.tasks.size - shown.size
                show(R.id.w_more, more > 0)
                text(R.id.w_more, "+$more more")
                v.setOnClickPendingIntent(R.id.w_more, open(context, Routes.Planner))
                show(R.id.w_list, d.tasks.isNotEmpty())
                show(R.id.w_empty, d.tasks.isEmpty())
                text(R.id.w_empty, "Nothing planned today.\nTap + to add a task.")
                v.setOnClickPendingIntent(R.id.w_add, quick(context, Routes.AddTask))
                v.setOnClickPendingIntent(R.id.w_root, open(context, Routes.Planner))
            }
        }
        return v
    }
}

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.background(this, context) { _, _ -> }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = Widgets.background(this, context) { _, _ -> }
}

class TodayWidgetProvider : BaseWidget()
class TodoWidgetProvider : BaseWidget()
class ExpenseWidgetProvider : BaseWidget()
class TimerWidgetProvider : BaseWidget()

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val task = intent.getStringExtra("task")
        Widgets.background(this, context) { db, repo -> Widgets.perform(db, repo, action, task) }
    }
}

@HiltWorker
class WidgetRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val db: LifeOsDatabase,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Widgets.refresh(applicationContext, db, fromWorker = true)
        return Result.success()
    }
}
