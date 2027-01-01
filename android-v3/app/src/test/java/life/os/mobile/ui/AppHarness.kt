package life.os.mobile.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import life.os.mobile.MainActivity
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.app.LifeOsRoot
import life.os.mobile.core.cloud.CloudSession
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.PayRule
import life.os.mobile.core.common.PlannerMath
import life.os.mobile.core.common.WorkPay
import life.os.mobile.core.data.BackupExporter
import life.os.mobile.core.data.BackupImporter
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.database.WorkSettingsEntity
import life.os.mobile.core.prefs.DevicePreferences
import life.os.mobile.core.security.SecretStore
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Duration

/** Hosts the real app UI on an in-memory Room database for Robolectric UI tests and screenshots. */
class AppHarness(private val rule: AndroidComposeTestRule<*, ComponentActivity>) {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: LifeOsDatabase = Room.inMemoryDatabaseBuilder(context, LifeOsDatabase::class.java).allowMainThreadQueries().build()
    val repo = LifeOsRepository(db, context)
    val device = DevicePreferences(context)
    val today: String = LifeOsTime.todayIso("Asia/Kolkata")
    lateinit var vm: LifeOsViewModel
    private val store = ViewModelStore()

    fun prepare(theme: String = "light", onboarded: Boolean = true) = runBlocking {
        life.os.mobile.core.cloud.CloudSession.uiTestSignedIn = true
        repo.initialize()
        repo.updatePreferences { it.copy(profileName = "Asha", theme = theme, onboardingCompleted = onboarded) }
        device.setReducedMotion(true)
        device.setGlassLevel(2)
        device.setJarvisPreview(false)
    }

    fun launch(route: String? = null) {
        MainActivity.pendingRoute = route
        rule.runOnUiThread {
            val secrets = SecretStore(context)
            val session = CloudSession(secrets)
            vm = LifeOsViewModel(repo, BackupImporter(db), BackupExporter(db), device, session, life.os.mobile.core.cloud.CloudSync(context, db, session, device), context)
            store.put("vm", vm)
            rule.activity.enableEdgeToEdge()
            rule.activity.setContent { LifeOsRoot(vm) }
        }
        waitFor { vm.state.value.ready && vm.state.value.error == null }
        settle()
    }

    fun waitFor(what: String = "condition", check: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            rule.mainClock.advanceTimeBy(50)
            rule.waitForIdle()
            if (check()) return
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what; error=${vm.state.value.error}")
            Thread.sleep(20)
        }
    }

    fun settle() {
        repeat(6) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
            rule.mainClock.advanceTimeBy(150)
            rule.waitForIdle()
        }
    }

    fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /** Draws every window, including dialogs and sheets, into one phone-sized bitmap. */
    fun render(): Bitmap {
        settle()
        val decor = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        rule.runOnUiThread {
            windows().filter { it.isShown && it.width > 0 }.forEach { view ->
                val params = view.layoutParams as? android.view.WindowManager.LayoutParams
                if (params != null && params.flags and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                    canvas.drawColor(android.graphics.Color.argb((params.dimAmount * 255).toInt(), 0, 0, 0))
                }
                val loc = IntArray(2).also { view.getLocationOnScreen(it) }
                if (view === decor && hardwareCopy(bitmap)) return@forEach
                canvas.save()
                canvas.translate(loc[0].toFloat(), loc[1].toFloat())
                view.draw(canvas)
                canvas.restore()
            }
        }
        return bitmap
    }

    /** Uses Android's hardware renderer so blur and render layers appear in captures. */
    private fun hardwareCopy(target: Bitmap): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 31) return false
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        var ok = false
        android.view.PixelCopy.request(rule.activity.window, target, { ok = it == android.view.PixelCopy.SUCCESS }, android.os.Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        return ok
    }

    /** Simulates system bars and, optionally, an open keyboard. Sizes are in dp. */
    fun insets(status: Int = 28, navigation: Int = 24, keyboard: Int = 0) {
        val d = rule.activity.resources.displayMetrics.density
        fun px(dp: Int) = androidx.core.graphics.Insets.of(0, 0, 0, (dp * d).toInt())
        val types = androidx.core.view.WindowInsetsCompat.Type.statusBars()
        val nav = androidx.core.view.WindowInsetsCompat.Type.navigationBars()
        val ime = androidx.core.view.WindowInsetsCompat.Type.ime()
        val built = androidx.core.view.WindowInsetsCompat.Builder()
            .setInsets(types, androidx.core.graphics.Insets.of(0, (status * d).toInt(), 0, 0)).setVisible(types, true)
            .setInsets(nav, px(navigation)).setVisible(nav, true)
            .setInsets(ime, px(keyboard)).setVisible(ime, keyboard > 0)
            .build()
        rule.runOnUiThread { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, built) }
        settle()
    }

    fun save(dir: String, name: String) {
        val file = File(dir, "$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { render().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun windows(): List<View> {
        val cls = Class.forName("android.view.WindowManagerGlobal")
        val global = cls.getMethod("getInstance").invoke(null)
        val field = cls.getDeclaredField("mViews").apply { isAccessible = true }
        return (field.get(global) as List<View>).toList()
    }

    fun close() {
        life.os.mobile.core.cloud.CloudSession.uiTestSignedIn = false
        rule.runOnUiThread { store.clear() }
        db.close()
    }

    fun seed() = runBlocking {
        val cash = db.accounts().all().first()
        repo.saveAccount(cash.copy(openingBalanceMinor = 3_500_00))
        repo.addAccount("HDFC Bank", "bank", 42_000_00, "HDFC")
        val bank = db.accounts().all().first { it.name == "HDFC Bank" }.id
        fun ago(d: Long) = PlannerMath.addDays(today, -d)
        repo.addTransaction("expense", 240_00, cash.id, "Dining & Coffee", "Lunch", today)
        repo.addTransaction("expense", 180_00, bank, "Transport", "Metro card", today, essentiality = "essential")
        repo.addTransaction("expense", 1_250_00, bank, "Groceries", "Weekly groceries", ago(1), essentiality = "essential")
        repo.addTransaction("expense", 799_00, bank, "Utilities & Internet", "Broadband", ago(3), essentiality = "essential")
        repo.addTransaction("expense", 450_00, cash.id, "Personal & Leisure", "Movie", ago(5))
        repo.addTransaction("income", 8_000_00, bank, "Freelance", "Logo design", ago(2), incomeSource = "freelance")
        repo.addTransaction("transfer", 2_000_00, bank, "Transfer", "ATM withdrawal", ago(4), toAccountId = cash.id)
        repo.addTransaction("expense", 6_400_00, bank, "Groceries", "Groceries", ago(35), essentiality = "essential")
        repo.addTransaction("income", 60_000_00, bank, "Salary", "Monthly pay", ago(35), incomeSource = "salary")
        repo.saveBudget(today.take(7), "__TOTAL__", 25_000_00)
        repo.saveBudget(today.take(7), "Dining & Coffee", 4_000_00)
        repo.saveBudget(today.take(7), "Groceries", 6_000_00)
        repo.addLoan("Car loan", 8_500_00, 300_000_00, 9.5, 48)
        val loan = db.financeExtra().allLoans().first().copy(lender = "SBI", paidInstallments = 12, paymentDay = 5, linkedAccountId = bank)
        repo.saveLoan(loan)
        repo.recordLoanPayment(loan, ago(25))
        repo.addSavingsGoal("Emergency fund", 150_000_00, 10_000_00, PlannerMath.addDays(today, 240), "Safety", 45_000_00)
        val saving = db.financeExtra().allSavings().first()
        repo.contributeToSavings(saving.id, 5_000_00, ago(6))

        repo.saveWorkSettings(WorkSettingsEntity(payRuleJson = WorkPay.encode(PayRule("monthly", 60_000_00, 26, 480, 1)), annualPaidLeaveDays = 12.0, updatedAt = today))
        (1L..8L).forEach { repo.saveWorkDay(ago(it), if (it == 4L) "paid_leave" else if (it == 6L) "day_off" else "worked", 1.0, "09:30", "18:30", 60, "") }
        repo.recordSalary(60_000_00, today, false, 60_000_00, bank, 1)

        repo.addTask("Send project update", today, "Deep Work", "10:00", "11:00", priority = "high")
        repo.addTask("Pay electricity bill", today, "Finance")
        repo.addTask("Evening walk", today, "Health", "19:00", "19:45")
        repo.toggleTask(db.tasks().all().first { it.title == "Pay electricity bill" })
        repo.addTask("Dentist appointment", PlannerMath.addDays(today, 1), "Health", "16:00", "17:00")

        repo.addHabit("Read 20 pages")
        repo.addHabit("Drink water")
        db.habits().allHabits().forEachIndexed { i, h ->
            (1L..5L).forEach { d -> if (d == 3L) repo.skipHabit(h, ago(d)) else repo.toggleHabit(h, ago(d), false) }
            if (i == 0) repo.toggleHabit(h, today, false)
        }
        repo.addJournal("Finished the first draft and had a calm evening with family.", today, "A steady day", "calm", "[\"work\"]", "[\"Good coffee\"]")
        repo.addSubject("Kotlin")
        val subject = db.growthExtra().allSubjects().first().copy(targetHoursPerWeek = 5.0)
        repo.saveSubject(subject)
        repo.addLearningNode(subject.id, "Coroutines", null, "topic")
        repo.addLearningNode(subject.id, "Flows", null, "topic")
        repo.saveLearningNode(db.growthExtra().allNodes().first { it.title == "Coroutines" }.copy(status = "completed"))
        repo.logStudySession(subject.id, 45, today, "")
        repo.logStudySession(subject.id, 30, ago(1), "")
        val milestones = "[{\"id\":\"m1\",\"title\":\"Save first half\",\"done\":true},{\"id\":\"m2\",\"title\":\"Book tickets\",\"done\":false}]"
        repo.addGoal("Trip to Japan", "yearly", PlannerMath.addDays(today, 200), saving.id)
        repo.saveGoal(db.goals().all().first().copy(progressPercent = 50, milestonesJson = milestones))
        repo.addProject("Portfolio site")
        repo.saveProject(db.growthExtra().allProjects().first().copy(stage = "in_progress", deadline = PlannerMath.addDays(today, 20), techStackJson = "[\"Kotlin\",\"Compose\"]", milestonesJson = milestones))
        repo.addCoding("Arrays practice")
        repo.saveCoding(db.growthExtra().allCoding().first().copy(kind = "exercise", language = "Kotlin", progressPercent = 40, exercisesCompleted = 8, targetExercises = 20))
    }
}
