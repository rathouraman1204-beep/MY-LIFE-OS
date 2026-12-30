package life.os.mobile.ui

import androidx.compose.ui.test.*
import life.os.mobile.core.common.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class PlanFlowTest : UiTest() {
    @Test
    fun addEditCompleteAndDeleteTask() {
        start("planner", seeded = false)
        tap("Add task")
        tap("Save task")
        see("Enter what needs doing.")
        type("What needs doing?", "Call mom")
        tap("More options")
        tap("High")
        tap("Save task")
        await("added") { state.tasks.singleOrNull()?.priority == "high" }
        tap("Call mom")
        type("What needs doing?", "Call dad")
        tap("Save changes")
        await("edited") { state.tasks.single().title == "Call dad" }
        tapIcon("Call dad")
        await("done") { state.tasks.single().status == "done" }
        tap("Call dad")
        tap("Delete task")
        tap("Delete")
        await("deleted") { state.tasks.isEmpty() }
    }

    @Test
    fun habitWithWeeklyTargetCanBeDoneAndSkipped() {
        start("habits", seeded = false)
        tap("Create habit")
        type("Habit name", "Gym")
        tap("Times per week")
        tap("Save habit")
        await("habit") { state.habits.singleOrNull()?.targetDaysPerWeek == 3 }
        tap("Mark done")
        await("done") { state.habitLogs.singleOrNull()?.status == "completed" }
        tap("Skip today")
        await("skipped") { state.habitLogs.singleOrNull()?.status == "skipped" }
    }

    @Test
    fun journalSavesMoodAndGratitude() {
        start("journal", seeded = false)
        tap("Write first entry")
        type("What's on your mind?", "Long walk")
        tap("Calm")
        tap("Add gratitude, wins, and tags")
        type("Grateful for", "Sunshine")
        tap("Save entry")
        await("entry") { state.journal.size == 1 }
        assertEquals("calm", state.journal.single().mood)
        assertEquals(listOf("Sunshine"), JsonLists.strings(state.journal.single().gratitudeJson))
        tap("Long walk")
        type("What's on your mind?", "Short walk")
        tap("Save entry")
        await("edited") { state.journal.single().content == "Short walk" }
    }

    @Test
    fun calendarAndReviewNavigate() {
        start("calendar")
        see("Evening walk")
        tap("Week")
        see("Evening walk")
        rule.runOnUiThread { life.os.mobile.MainActivity.pendingRoute = "monthly-review" }
        see("Tasks completed")
        tap("Tasks done")
        await("planner") { exists("Evening walk") }
        assertTrue(exists("Tasks"))
    }
}
