package life.os.mobile.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.Money
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumChip
import life.os.mobile.core.designsystem.ChromiumKpi
import life.os.mobile.core.designsystem.ChromiumPageHeader
import life.os.mobile.core.designsystem.ChromiumChatBubble
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumProgressIndicator
import life.os.mobile.core.designsystem.ChromiumSearchBar
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.ChromiumTaskRow
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.navigation.*
@Composable
fun MoneyHubScreen(state: LifeOsUiState, go: (String) -> Unit) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val month = state.today.take(7)
    val flow = FinanceMath.monthlyCashFlow(state.transactions, month)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Money", "This month’s cash flow from the local ledger.") }
        item {
            ChromiumCard {
                Text("Spent this month", color = colors.textMuted)
                Text(Money.format(flow.expenseMinor, currency), color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Income ${Money.format(flow.incomeMinor, currency)} · Surplus ${Money.format(flow.surplusMinor, currency)}", color = colors.success)
            }
        }
        item {
            listOf(
                "Overview" to Routes.Overview,
                "Quick expense" to Routes.QuickExpense,
                "Transactions" to Routes.Transactions,
                "Accounts" to Routes.Accounts,
                "Budgets" to Routes.Budgets,
                "EMI & Debt" to Routes.Emi,
                "Savings" to Routes.Savings,
                "Analytics" to Routes.Analytics,
                "What-if" to Routes.Simulator,
                "Salary & work" to Routes.Work,
            ).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    row.forEach { (label, route) ->
                        ChromiumCard(Modifier.weight(1f), onClick = { go(route) }) {
                            Text(label, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text("View details", color = colors.textMuted, fontSize = 12.sp)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (state.transactions.isEmpty()) item { ChromiumEmptyState("No transactions yet", "Tap + to add an expense or income.") }
        items(state.transactions.take(8), key = { it.id }) { tx ->
            ChromiumCard(onClick = { go(Routes.Transactions) }) {
                Text(tx.description, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${tx.type} · ${tx.category} · ${tx.date}", color = colors.textMuted, fontSize = 12.sp)
                Text(Money.format(if (tx.type == "expense") -tx.amountMinor else tx.amountMinor, currency), color = if (tx.type == "expense") colors.danger else colors.success)
            }
        }
    }
}
