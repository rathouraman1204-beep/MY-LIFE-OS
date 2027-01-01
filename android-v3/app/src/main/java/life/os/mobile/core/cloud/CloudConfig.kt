package life.os.mobile.core.cloud

/** Public client configuration for MY LIFE OS V2 Staging. Never put a service-role key here. */
object CloudConfig {
    const val PROJECT_NAME = "MY LIFE OS V2 Staging"
    const val PROJECT_REF = "iojbotrxgvonymwefhtq"
    const val URL = "https://iojbotrxgvonymwefhtq.supabase.co"
    const val REGION = "ap-south-1"
    const val ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImlvamJvdHJ4Z3Zvbnltd2VmaHRxIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTcyOTc3MzcsImV4cCI6MjExMjg3MzczN30.u5PT1-4O949wGo44XA3PKMEk0FmxoQkru3-dS502dFI"
    const val PAGE_SIZE = 250
    const val PUSH_CHUNK = 100

    val SYNCED_TABLES = listOf(
        "preferences",
        "accounts",
        "transactions",
        "budgets",
        "loans",
        "loanPayments",
        "savingsGoals",
        "savingsContributions",
        "subjects",
        "learningNodes",
        "studySessions",
        "codingItems",
        "projects",
        "habits",
        "habitLogs",
        "goals",
        "journalEntries",
        "tasks",
        "workDays",
        "workSettings",
    )
}
