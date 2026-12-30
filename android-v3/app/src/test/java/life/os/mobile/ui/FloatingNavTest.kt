package life.os.mobile.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class FloatingNavTest : UiTest() {
    private fun px(dp: Int) = with(rule.density) { dp.dp.toPx() }
    private fun bounds(m: SemanticsMatcher): Rect = rule.onNode(m).fetchSemanticsNode().boundsInRoot
    private val capsule get() = bounds(hasTestTag("nav-capsule"))
    private val plus get() = bounds(hasContentDescription("Quick add"))
    private val screen get() = rule.activity.window.decorView

    private fun assertFloating(navigation: Int) {
        assertTrue("gap between capsule and plus", plus.left - capsule.right >= px(10))
        assertTrue("left margin", capsule.left >= px(16))
        assertTrue("right margin", screen.width - plus.right >= px(16))
        assertTrue("clears system navigation", screen.height - capsule.bottom >= px(navigation + 10))
        assertTrue("plus target", plus.width >= px(48))
        listOf("today", "money", "jarvis").forEach {
            val b = bounds(hasTestTag("tab-$it"))
            assertTrue("$it target $b", b.width >= px(47) && b.height >= px(47))
        }
    }

    private fun assertListClearsBar() {
        val list = rule.onAllNodes(hasScrollToIndexAction())[0]
        assertTrue("content runs behind the bar", list.fetchSemanticsNode().boundsInRoot.bottom > capsule.bottom)
        list.performTouchInput { repeat(6) { swipeUp() } }
        app.settle()
        val lowest = list.onChildren().fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
        assertTrue("last item ends above the bar", lowest <= capsule.top)
    }

    @Test fun barFloatsAndContentScrollsClear() {
        start()
        app.insets(navigation = 48)
        assertFloating(48)
        assertTrue("more compact than before", capsule.height < px(64) && capsule.width < px(300))
        assertListClearsBar()
        tab("money")
        assertListClearsBar()
    }

    @Test fun keyboardHidesBarAndKeepsComposerVisible() {
        start("jarvis", seeded = false)
        app.insets()
        assertTrue(bounds(hasSetTextAction()).bottom <= capsule.top)
        app.insets(keyboard = 300)
        rule.onNodeWithTag("nav-capsule").assertDoesNotExist()
        assertTrue(bounds(hasSetTextAction()).bottom <= screen.height - px(300))
        app.insets()
        rule.onNodeWithTag("nav-capsule").assertExists()
    }

    @Test fun animatedNavigationSettles() {
        app.prepare("dark")
        db { app.device.setReducedMotion(false) }
        app.launch()
        tab("money")
        rule.onNodeWithTag("tab-money").assertIsSelected()
        rule.onNodeWithContentDescription("Quick add").performTouchInput { click() }
        app.settle()
        see("Expense")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun narrowScreenWithHugeFontKeepsTargets() {
        start(seeded = false)
        app.insets()
        assertFloating(24)
        tab("money")
        assertFloating(24)
    }

    @Test
    @Config(sdk = [30])
    fun olderAndroidWithoutBlurStillWorks() {
        start(seeded = false)
        tab("money")
        rule.onNodeWithTag("tab-money").assertIsSelected()
    }
}
