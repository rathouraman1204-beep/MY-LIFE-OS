package life.os.mobile.feature
import androidx.compose.ui.text.rememberTextMeasurer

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

fun routeIcon(route: String): ImageVector = when (route) {
    "today" -> Icons.Rounded.WbSunny
    "money" -> Icons.Rounded.AccountBalanceWallet
    Routes.Jarvis -> Icons.Rounded.AutoAwesome
    Routes.Work -> Icons.Rounded.Work
    Routes.Plan -> Icons.Rounded.EventNote
    Routes.Growth -> Icons.AutoMirrored.Rounded.TrendingUp
    Routes.Planner, Routes.AddTask -> Icons.Rounded.CheckCircle
    Routes.Calendar -> Icons.Rounded.CalendarMonth
    Routes.Habits -> Icons.Rounded.LocalFireDepartment
    Routes.Journal -> Icons.Rounded.EditNote
    Routes.WeeklyReview -> Icons.Rounded.DateRange
    Routes.MonthlyReview -> Icons.Rounded.Assessment
    Routes.Insights -> Icons.Rounded.Lightbulb
    Routes.Focus -> Icons.Rounded.Timer
    Routes.Learning -> Icons.Rounded.School
    Routes.Goals -> Icons.Rounded.Flag
    Routes.Projects -> Icons.Rounded.RocketLaunch
    Routes.Coding -> Icons.Rounded.Code
    Routes.QuickExpense -> Icons.Rounded.Payments
    Routes.Budgets -> Icons.Rounded.PieChart
    Routes.Backups -> Icons.Rounded.Backup
    Routes.Notifications -> Icons.Rounded.Notifications
    Routes.Settings -> Icons.Rounded.Settings
    else -> Icons.Rounded.Widgets
}

private fun <T> motion(reduced: Boolean): AnimationSpec<T> = if (reduced) snap() else spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

/** Floating pill with the main destinations and a separate add button on the same row. */
@Composable
fun BottomNav(selected: RootTab, onSelect: (RootTab) -> Unit, onAdd: () -> Unit) {
    val c = LocalChromium.current
    val reduced = LocalChromiumMotion.current.reducedMotion
    val tabs = RootTab.entries
    val index = tabs.indexOf(selected)
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 16.sp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val pillFill = if (c.dark) c.elevated else c.surface
    val shade = if (c.dark) Color.Black else c.accent.copy(alpha = 0.45f)

    Box(Modifier.fillMaxWidth().background(c.canvas).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            val gap = 12.dp
            val inner = maxWidth - 64.dp - gap - 10.dp
            val labelWidth = with(density) { tabs.maxOf { measurer.measure(it.label, style, maxLines = 1, softWrap = false).size.width }.toDp() }
            // With very large text only the selected tab keeps its label, beside the icon.
            val compact = labelWidth + 16.dp > inner / tabs.size
            val widths = tabs.map { t ->
                if (!compact) inner / tabs.size else if (t == selected) inner - 52.dp * (tabs.size - 1) else 52.dp
            }
            val animated = widths.mapIndexed { i, w -> animateDpAsState(w, motion(reduced), label = "w$i").value }
            val offset by animateDpAsState(widths.take(index).fold(0.dp) { a, b -> a + b }, motion(reduced), label = "offset")
            val height = if (compact) 64.dp else maxOf(64.dp, with(density) { 16.sp.toDp() } + 46.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.weight(1f).height(height).shadow(8.dp, CircleShape, ambientColor = shade, spotColor = shade)
                        .clip(CircleShape).background(pillFill).border(1.dp, c.border, CircleShape).padding(5.dp),
                ) {
                    Box(Modifier.offset(x = offset).width(animated[index]).fillMaxHeight().clip(CircleShape).background(c.accent))
                    Row(Modifier.fillMaxSize().selectableGroup()) {
                        tabs.forEachIndexed { i, t ->
                            val on = t == selected
                            val fg by animateColorAsState(if (on) c.accentForeground else c.textSecondary, if (reduced) snap() else tween(200), label = "fg")
                            val scale by animateFloatAsState(if (on) 1.08f else 1f, motion(reduced), label = "scale")
                            val icon: @Composable () -> Unit = { Icon(routeIcon(t.route), null, Modifier.size(24.dp).scale(scale), tint = fg) }
                            Box(
                                Modifier.width(animated[i]).fillMaxHeight().clip(CircleShape)
                                    .selectable(on, role = Role.Tab) { onSelect(t) }
                                    .testTag("tab-${t.route}").semantics { contentDescription = t.label },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (compact) Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    icon()
                                    if (on) FitText(t.label, style, fg, Modifier.clearAndSetSemantics {})
                                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    icon()
                                    Text(t.label, Modifier.clearAndSetSemantics {}, color = fg, style = style, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
                val plus = if (compact) 64.dp else height.coerceAtMost(72.dp)
                Box(
                    Modifier.size(plus).shadow(8.dp, CircleShape, ambientColor = shade, spotColor = shade).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(lerp(c.accent, Color.White, 0.12f), c.accent)))
                        .clickable(role = Role.Button, onClick = onAdd).semantics { contentDescription = "Quick add" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Add, null, Modifier.size(30.dp), tint = c.accentForeground) }
            }
        }
    }
}

private val DrawerGroups = listOf(
    "Planning" to listOf(Routes.Plan, Routes.Planner, Routes.Calendar, Routes.Habits, Routes.Journal),
    "Growth" to listOf(Routes.Growth, Routes.Focus, Routes.Learning, Routes.Goals, Routes.Projects, Routes.Coding),
    "Review" to listOf(Routes.WeeklyReview, Routes.MonthlyReview, Routes.Insights),
    "App" to listOf(Routes.Notifications, Routes.Backups, Routes.Settings),
)

@Composable
fun AppDrawer(state: LifeOsUiState, drawer: DrawerState, onOpen: (String) -> Unit) {
    val c = LocalChromium.current
    ModalDrawerSheet(drawer, Modifier.widthIn(max = 320.dp).testTag("drawer"), drawerContainerColor = c.canvas, drawerContentColor = c.textPrimary, drawerTonalElevation = 0.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 16.dp)) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(Icons.Rounded.Person, size = 44.dp)
                Column {
                    Text("AMAX", color = c.accent, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.5.sp)
                    Title(state.prefs?.profileName.orEmpty(), maxLines = 1)
                }
            }
            Spacer(Modifier.height(16.dp))
            val day = state.workDays.find { it.id == state.today }
            val salary = SalaryLedger.managedRowForMonth(state.transactions, state.month)
            ListCard {
                ListRow("Work & salary", listOfNotNull("Today: ${workLabel(day)}", salary?.let { state.money(it.amountMinor) }).joinToString(" · "),
                    routeIcon(Routes.Work), onClick = { onOpen(Routes.Work) }, chevron = true)
            }
            DrawerGroups.forEach { (group, routes) ->
                Text(group, Modifier.padding(start = 12.dp, top = 20.dp, bottom = 6.dp).semantics { heading() }, color = c.textMuted, style = MaterialTheme.typography.titleSmall)
                routes.forEach { r ->
                    val label = when (r) { Routes.Plan -> "Planning overview"; Routes.Growth -> "Growth overview"; else -> titleForRoute(r) }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) { onOpen(r) }.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        IconBadge(routeIcon(r), size = 34.dp)
                        Text(label, color = c.textPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
