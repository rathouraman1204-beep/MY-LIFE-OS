package life.os.mobile.core.navigation

enum class RootTab(val route: String, val label: String) {
    Today("today", "Today"),
    Money("money", "Money"),
    Jarvis("jarvis", "JARVIS"),
}

object Routes {
    const val Planner = "planner"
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
    DrawerDestination(Routes.Learning, "Learning Centre", "Productivity"),
    DrawerDestination(Routes.Work, "Work", "Productivity"),
    DrawerDestination(Routes.Planner, "Tasks", "Productivity"),
    DrawerDestination(Routes.Focus, "Focus", "Productivity"),
    DrawerDestination(Routes.Journal, "Journal", "Productivity"),
    DrawerDestination(Routes.Projects, "Projects", "Productivity"),
    DrawerDestination(Routes.Coding, "Coding", "Productivity"),
    DrawerDestination(Routes.Habits, "Habits", "Personal"),
    DrawerDestination(Routes.Goals, "Goals", "Personal"),
    DrawerDestination(Routes.Sync, "Cloud sync", "System"),
    DrawerDestination(Routes.Settings, "Settings", "System"),
)
