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

@Composable
fun MoneyHubScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val balances = remember(state.accounts, state.transactions) { FinanceMath.accountBalances(state.accounts, state.transactions) }
    val flow = remember(state.transactions, state.month) { FinanceMath.monthlyCashFlow(state.transactions, state.month) }
    val statuses = FinanceMath.budgetStatuses(state.budgets, state.transactions, state.month, state.today)
    val budget = DailyLogic.budgetSummary(statuses)
    val dues = state.loans.mapNotNull { l -> DailyLogic.nextDue(l, state.loanPayments, state.today)?.let { l to it } }.sortedBy { it.second }
    val saved = state.savings.sumOf { it.currentSavedMinor }
    val target = state.savings.sumOf { it.targetAmountMinor }

    ScreenList {
        item {
            HeroCard {
                HeroHeader("Total balance", state.money(balances.sumOf { it.balanceMinor }))
                HeroStats("Income in ${Labels.monthName(state.month)}" to state.money(flow.incomeMinor), "Spent in ${Labels.monthName(state.month)}" to state.money(flow.expenseMinor))
                if (flow.expectedIncomeMinor > 0) Text("${state.money(flow.expectedIncomeMinor)} more income expected", color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall)
                val roomy = usableWidth() >= 360
                val stack = largeText()
                if (stack) HeroButton("Expense", Icons.Rounded.Add, Modifier.fillMaxWidth()) { actions.add(QuickAdd.Expense) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!stack) HeroButton("Expense", Icons.Rounded.Add.takeIf { roomy }, Modifier.weight(1f)) { actions.add(QuickAdd.Expense) }
                    HeroButton("Income", Icons.Rounded.SouthWest.takeIf { roomy }, Modifier.weight(1f), primary = false) { actions.add(QuickAdd.Income) }
                    FilledIconButton({ actions.add(QuickAdd.Transfer) }, Modifier.size(48.dp), shape = RoundedCornerShape(14.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(Color.White.copy(alpha = 0.14f).compositeOver(c.hero), c.onHero)) {
                        Icon(Icons.Rounded.SwapHoriz, "Transfer")
                    }
                }
            }
        }
        item {
            Section("Accounts", "Manage", { actions.go(Routes.Accounts) }) {
                if (balances.isEmpty()) ListCard {
                    ListRow("Add your first account", "Cash, bank, or card", Icons.Rounded.AccountBalanceWallet, onClick = { actions.go(Routes.Accounts) }, chevron = true)
                } else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(balances, key = { it.account.id }) { b ->
                        ChromiumCard(Modifier.width(156.dp), onClick = { actions.openTransactions(b.account.id) }, padding = 14.dp, spacing = 6.dp) {
                            IconBadge(accountIcon(b.account.type), size = 32.dp)
                            Caption(b.account.name, maxLines = 1)
                            FitText(state.money(b.balanceMinor), MaterialTheme.typography.titleMedium, if (b.balanceMinor < 0) c.danger else c.textPrimary)
                        }
                    }
                }
            }
        }
        item {
            Section("Recent transactions", if (state.transactions.isEmpty()) null else "See all", { actions.go(Routes.Transactions) }) {
                if (state.transactions.isEmpty()) ListCard {
                    ListRow("No transactions yet", "Add an expense or import a backup in Settings.", Icons.AutoMirrored.Rounded.ReceiptLong, onClick = { actions.go(Routes.Transactions) }, chevron = true)
                } else Rows(state.transactions.take(4)) { tx -> TransactionRow(state, tx) { editing = tx.id } }
            }
        }
        item {
            Section("Plan your money") {
                ListCard {
                    ListRow("Budgets", when {
                        budget == null -> "Set a monthly spending limit"
                        budget.remainingMinor < 0 -> "${state.money(-budget.remainingMinor)} over budget"
                        else -> "${state.money(budget.remainingMinor)} left of ${state.money(budget.limitMinor)}"
                    }, Icons.Rounded.PieChart, if ((budget?.remainingMinor ?: 0) < 0) c.danger else c.accent, { actions.go(Routes.Budgets) }, chevron = true)
                    Hairline()
                    ListRow("Loans & EMI", dues.firstOrNull()?.let { (l, d) -> "${l.name}: ${state.money(l.emiMinor)} due ${Labels.shortDate(d)}" }
                        ?: if (state.loans.isEmpty()) "Track loans and EMI payments" else "All loans paid off",
                        Icons.Rounded.CreditCard, c.warning, { actions.go(Routes.Emi) }, chevron = true)
                    Hairline()
                    ListRow("Savings", if (state.savings.isEmpty()) "Save toward a goal" else "${state.money(saved)} saved of ${state.money(target)}",
                        Icons.Rounded.Savings, c.success, { actions.go(Routes.Savings) }, chevron = true)
                    Hairline()
                    ListRow("Spending insights", "Where your money goes each month", Icons.Rounded.BarChart, c.info, { actions.go(Routes.Analytics) }, chevron = true)
                    Hairline()
                    ListRow("What-if planner", "See how changes affect your future balance", Icons.Rounded.Tune, onClick = { actions.go(Routes.Simulator) }, chevron = true)
                }
            }
        }
    }
    state.transactions.find { it.id == editing }?.let { tx -> TransactionSheet(state, vm, tx) { editing = null } }
}
