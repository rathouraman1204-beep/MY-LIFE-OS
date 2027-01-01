package life.os.mobile.ui

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.lifecycle.ViewModelStore
import life.os.mobile.MainActivity
import life.os.mobile.R
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.cloud.CloudSession
import life.os.mobile.core.common.Money
import life.os.mobile.core.data.BackupExporter
import life.os.mobile.core.data.BackupImporter
import life.os.mobile.core.navigation.Routes
import life.os.mobile.core.security.SecretStore
import life.os.mobile.widget.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

abstract class WidgetBase : UiTest() {
    protected val ids = mutableMapOf<WidgetKind, Int>()
    protected val manager get() = AppWidgetManager.getInstance(app.context)
    private val store = ViewModelStore()
    protected var closed = false
    protected var message: String? = null

    @Before fun bind() {
        Widgets.override = app.db to app.repo
        WidgetKind.entries.forEachIndexed { i, k ->
            ids[k] = i + 1
            shadowOf(manager).addBoundWidget(i + 1, android.appwidget.AppWidgetProviderInfo().apply {
                provider = ComponentName(app.context, k.provider); initialLayout = k.auto
            })
        }
    }
    @After fun unbind() { rule.runOnUiThread { store.clear() }; Widgets.override = null }

    protected fun refresh() = db { Widgets.refresh(app.context, app.db) }
    protected fun view(k: WidgetKind): View = shadowOf(manager).getViewFor(ids[k]!!)
    protected fun text(k: WidgetKind, id: Int) = view(k).findViewById<TextView>(id)?.text?.toString()
    protected fun shown(k: WidgetKind, id: Int) = view(k).findViewById<View>(id).visibility == View.VISIBLE
    protected fun press(k: WidgetKind, id: Int) {
        assertTrue(view(k).findViewById<View>(id).performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }
    protected fun waitUntil(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle()
        }
    }
    protected fun launched(): Intent = shadowOf(app.context as Application).nextStartedActivity
    protected fun route(k: WidgetKind, id: Int): String? { press(k, id); return launched().getStringExtra(MainActivity.EXTRA_ROUTE) }
    protected fun timer() = db { app.db.study().getTimer()!! }
    protected fun backdate(minutes: Long) = db { app.db.study().upsertTimer(timer().copy(startedAtMs = System.currentTimeMillis() - minutes * 60_000)) }

    protected fun host(route: String) {
        rule.runOnUiThread {
            val session = CloudSession(SecretStore(app.context))
            app.vm = LifeOsViewModel(app.repo, BackupImporter(app.db), BackupExporter(app.db), app.device, session, life.os.mobile.core.cloud.CloudSync(app.context, app.db, session, app.device), app.context)
            store.put("vm", app.vm)
            rule.activity.setContent { QuickAddHost(app.vm, route, {}, { message = it }, { closed = true }) }
        }
        app.settle()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class WidgetTest : WidgetBase() {
    @Test
    fun widgetsFollowRecordChanges() {
        app.prepare(); app.seed(); refresh()
        assertEquals(Money.format(420_00), text(WidgetKind.Today, R.id.w_s1_v))
        assertEquals("1/3", text(WidgetKind.Today, R.id.w_s2_v))
        assertEquals("Next: 10:00 AM · Send project update", text(WidgetKind.Today, R.id.w_next))
        assertEquals(Money.format(420_00), text(WidgetKind.Expense, R.id.w_amount))
        assertTrue(shown(WidgetKind.Expense, R.id.w_bar))
        val cash = db { app.db.accounts().all().first().id }
        val id = db { app.repo.addTransaction("expense", 80_00, cash, "Transport", "Auto", app.today) }
        assertEquals(Money.format(500_00), text(WidgetKind.Expense, R.id.w_amount))
        assertEquals(Money.format(500_00), text(WidgetKind.Today, R.id.w_s1_v))
        db { app.repo.deleteTransaction(id) }
        assertEquals(Money.format(420_00), text(WidgetKind.Expense, R.id.w_amount))
        db { app.repo.addTask("Early run", app.today, startTime = "06:00") }
        assertEquals("Early run", text(WidgetKind.Tasks, R.id.w_t0))
        // Changes that skip the repository's own refresh are picked up by the observer.
        Widgets.observe(app.context, app.db)
        Thread.sleep(300)
        db { app.repo.configureTimer("pomodoro", 45) }
        waitUntil("timer length") { text(WidgetKind.Focus, R.id.w_time) == "45:00" }
    }

    @Test
    fun emptyWidgetsExplainAndLink() {
        app.prepare(); refresh()
        assertTrue(shown(WidgetKind.Tasks, R.id.w_empty))
        assertEquals("0/0", text(WidgetKind.Today, R.id.w_s2_v))
        assertFalse(shown(WidgetKind.Expense, R.id.w_bar))
        assertEquals("today", route(WidgetKind.Today, R.id.w_root))
        assertEquals("money", route(WidgetKind.Today, R.id.w_s1))
        assertEquals(Routes.Focus, route(WidgetKind.Today, R.id.w_s3))
        assertEquals(Routes.AddTask, route(WidgetKind.Today, R.id.w_next))
        assertEquals(Routes.QuickExpense, route(WidgetKind.Expense, R.id.w_add))
        assertEquals(Routes.Transactions, route(WidgetKind.Expense, R.id.w_root))
        assertEquals(Routes.Focus, route(WidgetKind.Focus, R.id.w_root))
        assertEquals(Routes.Planner, route(WidgetKind.Tasks, R.id.w_root))
        assertEquals(Routes.AddTask, route(WidgetKind.Tasks, R.id.w_add))
    }

    @Test
    fun taskCanBeTickedFromTheWidget() {
        app.prepare(); app.seed(); refresh()
        press(WidgetKind.Tasks, R.id.w_c0)
        waitUntil("ticked") { text(WidgetKind.Today, R.id.w_s2_v) == "2/3" && text(WidgetKind.Tasks, R.id.w_sub) == "2 of 3 done" }
        assertEquals("done", db { app.db.tasks().all() }.single { it.title == "Send project update" }.status)
        assertEquals("2 of 3 done", text(WidgetKind.Tasks, R.id.w_sub))
    }

    @Test
    fun focusControlsWorkFromTheWidget() {
        app.prepare(); refresh()
        assertFalse(shown(WidgetKind.Focus, R.id.w_stop))
        press(WidgetKind.Focus, R.id.w_main)
        waitUntil("running") { text(WidgetKind.Focus, R.id.w_main_label) == "Pause" }
        val clock = view(WidgetKind.Focus).findViewById<Chronometer>(R.id.w_clock)
        assertTrue(clock.visibility == View.VISIBLE && clock.isCountDown)
        backdate(10)
        press(WidgetKind.Focus, R.id.w_main)
        waitUntil("paused") { text(WidgetKind.Focus, R.id.w_main_label) == "Resume" }
        assertEquals("15:00", text(WidgetKind.Focus, R.id.w_time))
        press(WidgetKind.Focus, R.id.w_main)
        waitUntil("resumed") { text(WidgetKind.Focus, R.id.w_main_label) == "Pause" }
        press(WidgetKind.Focus, R.id.w_stop)
        waitUntil("stopped") { text(WidgetKind.Focus, R.id.w_main_label) == "Start" }
        assertEquals(10, db { app.db.study().allSessions() }.single().durationMinutes)
    }

    @Test
    fun expiredCountdownIsSavedOnce() {
        app.prepare()
        db { app.repo.startTimer() }
        backdate(40)
        refresh(); refresh()
        assertEquals("idle", timer().status)
        assertEquals(25, db { app.db.study().allSessions() }.single().durationMinutes)
    }

    @Test
    fun quickExpenseFromWidgetSaves() {
        app.prepare(); refresh()
        press(WidgetKind.Expense, R.id.w_add)
        val intent = launched()
        assertEquals(QuickAddActivity::class.java.name, intent.component?.className)
        host(intent.getStringExtra(MainActivity.EXTRA_ROUTE)!!)
        rule.onNodeWithTag("expense-amount").performTextReplacement("120")
        tap("Save ${Money.format(120_00)}")
        await("closed") { closed }
        assertEquals("${Money.format(120_00)} expense saved", message)
        assertEquals(Money.format(120_00), text(WidgetKind.Expense, R.id.w_amount))
    }

    @Test
    fun addTaskFromWidgetSaves() {
        app.prepare(); refresh()
        host(Routes.AddTask)
        type("What needs doing?", "Water plants")
        tap("Save task")
        await("closed") { closed }
        assertEquals("Water plants", text(WidgetKind.Tasks, R.id.w_t0))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class WidgetCapture : WidgetBase() {
    private val dir get() = System.getProperty("lifeos.screenshots").orEmpty()
    private fun dp(v: Int) = v * 2

    private fun page(name: String, dark: Boolean, items: List<Pair<WidgetKind, Int>>) {
        val ctx = rule.activity
        val data = db { WidgetData.load(app.db) }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                if (dark) intArrayOf(0xFF3B3355.toInt(), 0xFF101820.toInt()) else intArrayOf(0xFFB9C7E8.toInt(), 0xFFE8C9D8.toInt()))
        }
        items.forEach { (k, h) ->
            val holder = FrameLayout(ctx)
            holder.addView(Widgets.render(ctx, k, data, h).apply(ctx, holder))
            root.addView(holder, LinearLayout.LayoutParams(-1, dp(h)).apply { bottomMargin = dp(16) })
        }
        root.measure(View.MeasureSpec.makeMeasureSpec(dp(393), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dp(852), View.MeasureSpec.EXACTLY))
        root.layout(0, 0, dp(393), dp(852))
        val bmp = Bitmap.createBitmap(dp(393), dp(852), Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        java.io.File(dir).mkdirs()
        java.io.File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun all(theme: String) {
        assumeTrue(dir.isNotBlank())
        val dark = theme == "dark"
        val set = listOf(WidgetKind.Today to 175, WidgetKind.Expense to 185, WidgetKind.Focus to 185, WidgetKind.Tasks to 160)
        val set2 = listOf(WidgetKind.Today to 180, WidgetKind.Expense to 190, WidgetKind.Tasks to 240)
        app.prepare(theme)
        page("widgets-empty-$theme", dark, set)
        app.seed()
        page("widgets-$theme", dark, set2)
        page("widgets-focus-idle-$theme", dark, listOf(WidgetKind.Focus to 190))
        db { app.repo.startTimer() }; backdate(8)
        page("widgets-focus-running-$theme", dark, listOf(WidgetKind.Today to 180, WidgetKind.Focus to 190))
        db { app.repo.pauseTimer() }
        page("widgets-focus-paused-$theme", dark, listOf(WidgetKind.Focus to 190))
    }
    @Test fun light() = all("light")
    @Test fun dark() = all("dark")
    @Test @Config(fontScale = 1.5f) fun largeFont() {
        assumeTrue(dir.isNotBlank()); app.prepare(); app.seed()
        db { app.repo.startTimer(); app.repo.pauseTimer() }
        page("widgets-font150", false, listOf(WidgetKind.Today to 220, WidgetKind.Focus to 220, WidgetKind.Tasks to 260))
    }
}
