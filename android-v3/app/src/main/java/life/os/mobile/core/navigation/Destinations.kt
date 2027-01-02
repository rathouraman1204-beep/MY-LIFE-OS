package life.os.mobile.core.navigation

enum class RootTab(val route: String, val label: String) {
    Today("today", "Today"),
    Money("money", "Money"),
    Jarvis("jarvis", "JARVIS"),
}

object Routes {
    const val Jarvis = "jarvis"
    const val Plan = "plan"
    const val Growth = "growth"
    const val AddTask = "add-task"
    const val Planner = "planner"
    const val Calendar = "calendar"
    const val Habits = "habits"
    const val Journal = "journal"
    const val Search = "search"
    const val Settings = "settings"
    const val Work = "work"
    const val Focus = "focus"
    const val Learning = "learning"
    const val Goals = "goals"
    const val Projects = "projects"
    const val Coding = "coding"
    const val Sync = "sync"
    const val Overview = "overview"
    const val QuickExpense = "quick-expense"
    const val Transactions = "transactions"
    const val Accounts = "accounts"
    const val Budgets = "budgets"
    const val Emi = "emi"
    const val Savings = "savings"
    const val Analytics = "analytics"
    const val Simulator = "simulator"
    const val WeeklyReview = "weekly-review"
    const val MonthlyReview = "monthly-review"
    const val Protection = "protection"
    const val Limits = "app-limits"
    const val WebFilter = "web-filter"
    const val SnapCheck = "snap-check"
    const val Phone = "phone"
    const val Backups = "backups"
    const val Notifications = "notifications"
    const val Insights = "insights"
    const val Unavailable = "unavailable"
    const val Places = "places"
    const val Cloud = "cloud"
    const val Assistant = "digital-assistant"
}

data class Destination(val route: String, val label: String, val group: String)

val Destinations = listOf(
    Destination(RootTab.Today.route, "Today", "Home"),
    Destination(RootTab.Money.route, "Money", "Money"),
    Destination(Routes.Plan, "Planning", "Plan"),
    Destination(Routes.Growth, "Growth", "Growth"),
    Destination(Routes.Work, "Work & salary", "Work"),
    Destination(Routes.Jarvis, "JARVIS", "Home"),
    Destination(Routes.QuickExpense, "Add expense", "Money"),
    Destination(Routes.AddTask, "Add task", "Plan"),
    Destination(Routes.Transactions, "Transactions", "Money"),
    Destination(Routes.Accounts, "Accounts", "Money"),
    Destination(Routes.Budgets, "Budgets", "Money"),
    Destination(Routes.Emi, "Loans & EMI", "Money"),
    Destination(Routes.Savings, "Savings", "Money"),
    Destination(Routes.Analytics, "Spending insights", "Money"),
    Destination(Routes.Simulator, "What-if planner", "Money"),
    Destination(Routes.Planner, "Tasks", "Plan"),
    Destination(Routes.Calendar, "Calendar", "Plan"),
    Destination(Routes.Habits, "Habits", "Plan"),
    Destination(Routes.Journal, "Journal", "Plan"),
    Destination(Routes.WeeklyReview, "Weekly review", "Plan"),
    Destination(Routes.MonthlyReview, "Monthly review", "Plan"),
    Destination(Routes.Insights, "Insights", "Plan"),
    Destination(Routes.Focus, "Focus", "Growth"),
    Destination(Routes.Protection, "Protection", "Growth"),
    Destination(Routes.SnapCheck, "Snapchat diagnostics", "Growth"),
    Destination(Routes.Limits, "App limits", "Growth"),
    Destination(Routes.WebFilter, "Website filter", "Growth"),
    Destination(Routes.Learning, "Learning", "Growth"),
    Destination(Routes.Goals, "Goals", "Growth"),
    Destination(Routes.Projects, "Projects", "Growth"),
    Destination(Routes.Coding, "Coding", "Growth"),
    Destination(Routes.Search, "Search", "Home"),
    Destination(Routes.Settings, "Settings", "Settings"),
    Destination(Routes.Notifications, "Reminders", "Settings"),
    Destination(Routes.Backups, "Backup & import", "Settings"),
    Destination(Routes.Phone, "Widgets & shortcuts", "Settings"),
    Destination(Routes.Unavailable, "Unavailable in V3", "Settings"),
    Destination(Routes.Places, "Places", "Settings"),
    Destination(Routes.Cloud, "Cloud", "Settings"),
    Destination(Routes.Assistant, "Digital Assistant", "Settings"),
)

fun rootTabFor(route: String): RootTab? = RootTab.entries.find { it.route == route }

fun titleForRoute(route: String): String = Destinations.find { it.route == route }?.label ?: "AMAX"

/** Maps older route names onto current ones and rejects unknown routes. */
fun resolveRoute(route: String?): String? = when {
    route.isNullOrBlank() -> null
    route == Routes.Overview -> RootTab.Money.route
    route == Routes.Sync -> Routes.Cloud
    Destinations.any { it.route == route } -> route
    else -> null
}
