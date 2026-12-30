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
class GrowthFlowTest : UiTest() {
    @Test
    fun focusTimerConfiguresRunsAndLogs() {
        start("focus", seeded = false)
        tap("45m")
        await("45") { state.timer?.targetDurationMs == 45 * 60_000L }
        see("45:00")
        tap("Start focus")
        await("running") { state.timer?.status == "running" }
        tap("Pause")
        await("paused") { state.timer?.status == "paused" }
        tap("Finish")
        await("idle") { state.timer?.status == "idle" }
        tap("Stopwatch")
        await("stopwatch") { state.timer?.mode == "stopwatch" }
        tap("Log time")
        type("Minutes", "40")
        tap("Save session")
        await("logged") { state.studySessions.singleOrNull()?.durationMinutes == 40 }
    }

    @Test
    fun finishedCountdownIsCappedAndSaved() {
        start(seeded = false)
        db {
            val t = app.db.study().getTimer()!!
            app.db.study().upsertTimer(t.copy(status = "running", startedAtMs = System.currentTimeMillis() - 3 * 3_600_000L))
        }
        await("auto saved") { state.studySessions.size == 1 && state.timer?.status == "idle" }
        assertEquals(25, state.studySessions.single().durationMinutes)
    }

    @Test
    fun subjectTopicsAndLinkToFocus() {
        start("learning", seeded = false)
        tap("Add subject")
        type("Subject name", "Spanish")
        type("Hours per week", "3")
        tap("Save subject")
        await("subject") { state.subjects.size == 1 }
        tap("Spanish")
        tap("Add topic")
        type("Topic", "Verbs")
        tap("Save topic")
        await("topic") { state.nodes.size == 1 }
        tapIcon("Verbs")
        await("done") { state.nodes.single().status == "completed" }
        tapIcon("Back")
        see("1 of 1 topic done")
        tap("Spanish")
        tap("Focus")
        await("linked") { state.timer?.subjectId == state.subjects.single().id }
        see("Start focus")
    }

    @Test
    fun goalMilestonesDriveProgress() {
        start("goals", seeded = false)
        tap("Create goal")
        type("Goal", "Run 10k")
        type("New milestone", "Buy shoes")
        tapIcon("Add milestone")
        tap("Save goal")
        await("goal") { state.goals.size == 1 }
        tapIcon("Buy shoes")
        await("complete") { state.goals.single().status == "completed" && state.goals.single().progressPercent == 100 }
    }

    @Test
    fun projectsAndCoding() {
        start("projects")
        tapIcon("Book tickets")
        await("milestone") { JsonLists.milestones(state.projects.single().milestonesJson).all { it.done } }
        rule.runOnUiThread { life.os.mobile.MainActivity.pendingRoute = "coding" }
        tap("Add 1 exercise")
        await("exercise") { state.coding.single().exercisesCompleted == 9 }
        assertTrue(state.coding.single().progressPercent == 45)
    }
}
