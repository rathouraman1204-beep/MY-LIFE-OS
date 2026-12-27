package life.os.mobile.core.navigation

enum class RootTab(val route: String, val label: String) {
    Today("today", "Today"),
    Money("money", "Money"),
    Jarvis("jarvis", "JARVIS"),
}

object Routes {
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
    const val Phone = "phone"
    const val Backups = "backups"
    const val Notifications = "notifications"
    const val Insights = "insights"
}

data class DrawerDestination(
    val route: String,
    val label: String,
    val group: String,
)

val DrawerItems = listOf(
    DrawerDestination(RootTab.Today.route, "Today", "Workspace"),
    DrawerDestination(RootTab.Money.route, "Money", "Workspace"),
    DrawerDestination(RootTab.Jarvis.route, "JARVIS", "Workspace"),
    DrawerDestination(Routes.Planner, "Planner", "Productivity"),
    DrawerDestination(Routes.Calendar, "Calendar", "Productivity"),
    DrawerDestination(Routes.Learning, "Learning Centre", "Productivity"),
    DrawerDestination(Routes.Work, "Salary & work", "Money"),
    DrawerDestination(Routes.Focus, "Focus", "Productivity"),
    DrawerDestination(Routes.Journal, "Journal", "Productivity"),
    DrawerDestination(Routes.Projects, "Projects", "Productivity"),
    DrawerDestination(Routes.Coding, "Coding", "Productivity"),
    DrawerDestination(Routes.WeeklyReview, "Weekly Review", "Productivity"),
    DrawerDestination(Routes.MonthlyReview, "Monthly Review", "Productivity"),
    DrawerDestination(Routes.Insights, "Insights", "Productivity"),
    DrawerDestination(Routes.Habits, "Habits", "Personal"),
    DrawerDestination(Routes.Goals, "Goals", "Personal"),
    DrawerDestination(Routes.Overview, "Financial overview", "Money"),
    DrawerDestination(Routes.QuickExpense, "Quick expense", "Money"),
    DrawerDestination(Routes.Transactions, "Transactions", "Money"),
    DrawerDestination(Routes.Accounts, "Accounts", "Money"),
    DrawerDestination(Routes.Budgets, "Budgets", "Money"),
    DrawerDestination(Routes.Emi, "EMI & Debt", "Money"),
    DrawerDestination(Routes.Savings, "Savings", "Money"),
    DrawerDestination(Routes.Analytics, "Analytics", "Money"),
    DrawerDestination(Routes.Simulator, "What-if", "Money"),
    DrawerDestination(Routes.Notifications, "Notifications", "System"),
    DrawerDestination(Routes.Backups, "Backups", "System"),
    DrawerDestination(Routes.Sync, "Cloud sync", "System"),
    DrawerDestination(Routes.Protection, "Digital Protection", "System"),
    DrawerDestination(Routes.Phone, "Phone services", "System"),
    DrawerDestination(Routes.Settings, "Settings", "System"),
)

fun titleForRoute(route: String, todayLabel: String): String = when (route) {
    RootTab.Money.route -> "Money"
    RootTab.Jarvis.route -> "JARVIS"
    Routes.Settings -> "Settings"
    Routes.Work -> "Salary & work"
    Routes.Focus -> "Focus"
    Routes.Learning -> "Learning Centre"
    Routes.Goals -> "Goals"
    Routes.Projects -> "Projects"
    Routes.Coding -> "Coding"
    Routes.Sync -> "Cloud sync"
    Routes.Planner -> "Planner"
    Routes.Calendar -> "Calendar"
    Routes.Habits -> "Habits"
    Routes.Journal -> "Journal"
    Routes.Search -> "Search"
    Routes.Overview -> "Financial overview"
    Routes.QuickExpense -> "Quick expense"
    Routes.Transactions -> "Transactions"
    Routes.Accounts -> "Accounts"
    Routes.Budgets -> "Budgets"
    Routes.Emi -> "EMI & Debt"
    Routes.Savings -> "Savings"
    Routes.Analytics -> "Analytics"
    Routes.Simulator -> "What-if"
    Routes.WeeklyReview -> "Weekly Review"
    Routes.MonthlyReview -> "Monthly Review"
    Routes.Protection -> "Digital Protection"
    Routes.Phone -> "Phone services"
    Routes.Backups -> "Backups"
    Routes.Notifications -> "Notifications"
    Routes.Insights -> "Insights"
    else -> todayLabel
}
