package life.os.mobile.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.runBlocking
import life.os.mobile.app.LifeOsUiState
import org.junit.After
import org.junit.Rule

/** Shared interaction helpers for Robolectric flow tests. */
abstract class UiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    protected val app by lazy { AppHarness(rule) }
    protected val state: LifeOsUiState get() = app.vm.state.value

    protected fun start(route: String? = null, seeded: Boolean = true, theme: String = "light", onboarded: Boolean = true) {
        app.prepare(theme, onboarded)
        if (seeded) app.seed()
        app.launch(route)
    }

    @After fun tearDown() = app.close()

    protected fun <T> db(block: suspend () -> T): T = runBlocking { block() }
    protected fun await(what: String, check: () -> Boolean) = app.waitFor(what, check)

    protected fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty()

    protected fun see(text: String, substring: Boolean = false) {
        if (!exists(text, substring)) scrollTo(hasText(text, substring))
        await("text '$text'") { exists(text, substring) }
    }

    private fun scrollTo(m: SemanticsMatcher) {
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        val n = lists.fetchSemanticsNodes().size
        if (n > 0) runCatching { lists[n - 1].performScrollToNode(m) }
    }

    protected fun click(m: SemanticsMatcher) {
        if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) scrollTo(m)
        await("node ${m.description}") { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        val nodes = rule.onAllNodes(m)
        val node = nodes[nodes.fetchSemanticsNodes().size - 1]
        runCatching { node.performScrollTo() }
        // Touch injection is unreliable inside Robolectric sheet windows, so use the click action when present.
        if (node.fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)) {
            node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        } else node.performClick()
        app.settle()
    }

    protected fun tap(text: String) = click(hasText(text) and hasClickAction())
    protected fun tapIcon(label: String) = click(hasContentDescription(label))
    protected fun tab(route: String) = click(hasTestTag("tab-$route"))

    protected fun type(label: String, value: String) {
        val m = hasSetTextAction() and hasText(label, substring = true)
        await("field '$label'") { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        val nodes = rule.onAllNodes(m)
        nodes[nodes.fetchSemanticsNodes().size - 1].performTextReplacement(value)
        app.settle()
    }
}
