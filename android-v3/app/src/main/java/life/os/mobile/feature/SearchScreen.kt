package life.os.mobile.feature

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*

private data class Hit(val kind: String, val title: String, val detail: String, val open: () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val actions = LocalActions.current
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    fun has(vararg v: String?) = v.any { it?.contains(q, ignoreCase = true) == true }
    fun hit(kind: String, title: String, detail: String, route: String) = Hit(kind, title, detail) { actions.go(route) }
    val hits = if (q.isEmpty()) emptyList() else buildList {
        Destinations.filter { it.route != Routes.Search && has(it.label) }.forEach { add(hit("Screens", it.label, it.group, it.route)) }
        state.tasks.filter { has(it.title, it.notes) }.sortedByDescending { it.date }.distinctBy { it.title to it.recurrence.takeIf { r -> r != "none" }.let { r -> r ?: it.id } }
            .forEach { t -> add(Hit("Tasks", t.title, Labels.relative(t.date, state.today)) { actions.openPlanner(t.date) }) }
        state.transactions.filter { has(it.description, it.category, it.notes) }.forEach { add(hit("Transactions", it.description, "${Labels.shortDate(it.date)} · ${state.money(it.amountMinor)}", Routes.Transactions)) }
        state.accounts.filter { has(it.name, it.institution) }.forEach { add(hit("Accounts", it.name, Labels.of(it.type), Routes.Accounts)) }
        state.loans.filter { has(it.name, it.lender) }.forEach { add(hit("Loans", it.name, state.money(it.emiMinor), Routes.Emi)) }
        state.savings.filter { has(it.name) }.forEach { add(hit("Savings", it.name, state.money(it.currentSavedMinor), Routes.Savings)) }
        state.habits.filter { has(it.name) }.forEach { add(hit("Habits", it.name, it.category, Routes.Habits)) }
        state.journal.filter { has(it.title, it.content) }.forEach { add(hit("Journal", it.title ?: it.content.take(60), Labels.shortDate(it.date), Routes.Journal)) }
        state.goals.filter { has(it.title) }.forEach { add(hit("Goals", it.title, "${it.progressPercent}%", Routes.Goals)) }
        state.subjects.filter { has(it.name) }.forEach { add(hit("Learning", it.name, "Subject", Routes.Learning)) }
        state.nodes.filter { has(it.title) }.forEach { add(hit("Learning", it.title, Labels.of(it.status), Routes.Learning)) }
        state.projects.filter { has(it.title) }.forEach { add(hit("Projects", it.title, Labels.of(it.stage), Routes.Projects)) }
        state.coding.filter { has(it.title, it.language) }.forEach { add(hit("Coding", it.title, "${it.progressPercent}%", Routes.Coding)) }
    }
    ScreenList(24.dp) {
        item { ChromiumSearchBar(query, { query = it }, "Search tasks, expenses, screens…") }
        if (q.isEmpty()) {
            if (state.recentSearches.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader("Recent")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.recentSearches.take(8).forEach { r -> ChromiumChip(r.query, false, { query = r.query }, icon = Icons.Rounded.History) }
                    }
                }
            }
            item {
                Column {
                    SectionHeader("Shortcuts")
                    Rows(listOf(Routes.QuickExpense, Routes.Calendar, Routes.Focus, Routes.Budgets, Routes.Backups)) { r ->
                        ListRow(titleForRoute(r), icon = routeIcon(r), onClick = { actions.go(r) }, chevron = true)
                    }
                }
            }
        } else if (hits.isEmpty()) {
            item { EmptyState(Icons.Rounded.SearchOff, "No results", "Nothing matches \"$q\". Try a shorter word.") }
        }
        hits.groupBy { it.kind }.forEach { (kind, list) ->
            item(key = kind) {
                Column {
                    SectionHeader(if (list.size > 6) "$kind (6 of ${list.size})" else kind)
                    Rows(list.take(6)) { h -> ListRow(h.title, h.detail, onClick = { vm.rememberSearch(q); h.open() }, chevron = true) }
                }
            }
        }
    }
}
