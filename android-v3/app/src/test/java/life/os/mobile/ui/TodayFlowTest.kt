package life.os.mobile.ui

import androidx.compose.ui.test.*
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.common.Money
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class TodayFlowTest : UiTest() {
    private fun amount(v: String) = rule.onNodeWithTag("expense-amount").performTextReplacement(v)

    @Test
    fun todayShowsTheDailyActions() {
        start()
        listOf("Balance", "Spent today", "Add expense", "Focus", "Start", "Work", "Mark worked", "Tasks · 1/3", "JARVIS").forEach { see(it) }
        see("Habits · 1/2")
    }

    @Test
    fun quickExpenseSavesUpdatesTotalsAndUndoes() {
        start()
        val before = DailyLogic.totalBalance(state.accounts, state.transactions)
        tap("Add expense")
        tap("Save expense")
        see("Enter an amount greater than 0.")
        amount("150")
        tap("Petrol")
        type("Note", "Fuel stop")
        tap("Cash")
        tap("Save ${Money.format(150_00)}")
        await("expense saved") { state.transactions.any { it.description == "Fuel stop" } }
        val tx = db { app.db.transactions().all() }.single { it.description == "Fuel stop" }
        assertEquals(150_00L, tx.amountMinor)
        assertEquals("Transport", tx.category)
        assertEquals(app.today, tx.date)
        assertEquals("Cash", state.accounts.single { it.id == tx.accountId }.name)
        see(Money.format(570_00))
        see(Money.format(before - 150_00))
        tap("Undo")
        await("undo") { state.transactions.none { it.id == tx.id } }
        see(Money.format(420_00))
    }

    @Test
    fun tasksHabitsFocusAndWorkActFromToday() {
        start()
        tap("Mark worked")
        await("work") { state.workDays.any { it.id == app.today && it.status == "worked" } }
        tap("Start")
        await("focus") { state.timer?.status == "running" }
        tap("Pause")
        await("pause") { state.timer?.status == "paused" }
        see("Resume")
        tapIcon("Evening walk")
        await("task") { state.tasks.single { it.title == "Evening walk" }.status == "done" }
        val habit = state.habits.first { h -> state.habitLogs.none { it.habitId == h.id && it.date == app.today } }
        tapIcon(habit.name)
        await("habit") { state.habitLogs.any { it.habitId == habit.id && it.date == app.today } }
    }

    @Test
    fun tabsAndBackBehaveConsistently() {
        start(seeded = false)
        tab("money"); tab("plan"); tab("growth"); tab("work")
        rule.onNodeWithTag("tab-work").assertIsSelected()
        tapIcon("Settings")
        see("Settings")
        app.back()
        rule.onNodeWithTag("tab-work").assertIsSelected()
        tap("JARVIS")
        tapIcon("Back")
        rule.onNodeWithTag("tab-work").assertIsSelected()
        app.back()
        rule.onNodeWithTag("tab-today").assertIsSelected()
    }

    @Test
    fun onboardingLeadsToToday() {
        start(seeded = false, onboarded = false)
        type("Your name", "Ravi")
        tap("Dark")
        tap("Enter LIFE OS")
        await("onboarded") { state.prefs?.onboardingCompleted == true }
        assertEquals("dark", state.prefs?.theme)
        see("Ravi", substring = true)
    }
}
