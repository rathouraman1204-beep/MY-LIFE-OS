# LIFE OS V2.0 — Database Entity-Relationship Diagram

```mermaid
erDiagram
    AUTH_USERS ||--|| PROFILES : owns
    AUTH_USERS ||--|| USER_PREFERENCES : configures
    AUTH_USERS ||--o{ USER_DEVICES : registers
    AUTH_USERS ||--o{ USER_SESSIONS : maintains
    AUTH_USERS ||--o{ INTEGRATION_CONNECTIONS : connects
    AUTH_USERS ||--o{ LIFE_OS_RECORDS : syncs_v1_compat

    FINANCIAL_ACCOUNTS ||--o{ TRANSACTIONS : source_account
    FINANCIAL_ACCOUNTS ||--o{ TRANSACTIONS : dest_account
    LOANS ||--o{ EMI_SCHEDULES : schedules
    LOANS ||--o{ LOAN_PAYMENTS : tracks
    TRANSACTIONS ||--o{ LOAN_PAYMENTS : pays
    SAVINGS_GOALS ||--o{ SAVINGS_CONTRIBUTIONS : receives
    TRANSACTIONS ||--o{ SAVINGS_CONTRIBUTIONS : funds
    TRANSACTIONS ||--o{ FUEL_LOGS : links_without_duplication
    TRANSACTIONS ||--o{ EXPENSE_ATTACHMENTS : attaches
    VAULT_FILES ||--o{ EXPENSE_ATTACHMENTS : stores

    WORKPLACES ||--o{ ATTENDANCE_EVENTS : detects
    WORK_DAYS ||--o{ ATTENDANCE_EVENTS : aggregates
    WORK_DAYS ||--o{ SALARY_ADJUSTMENTS : modifies
    PAYROLL_RUNS ||--o{ SALARY_ADJUSTMENTS : settles

    SUBJECTS ||--o{ LEARNING_NODES : contains
    LEARNING_NODES ||--o{ LEARNING_NODES : parent_child
    SUBJECTS ||--o{ STUDY_SESSIONS : logs
    PROJECTS ||--o{ PROJECT_MILESTONES : tracks
    PROJECTS ||--o{ PROJECT_ISSUES : manages
    GITHUB_REPOSITORIES ||--o{ PROJECT_ISSUES : syncs
    GITHUB_REPOSITORIES ||--o{ GITHUB_EVENTS : records

    HABITS ||--o{ HABIT_LOGS : records
    GOALS ||--o{ PLANNER_TASKS : links
    CARE_ROUTINES ||--o{ CARE_ROUTINE_LOGS : tracks
    VEHICLES ||--o{ FUEL_LOGS : fuels
    VEHICLES ||--o{ VEHICLE_MAINTENANCE_LOGS : services
    VEHICLES ||--o{ VEHICLE_COMPLIANCE_DOCS : insures

    VAULT_FOLDERS ||--o{ VAULT_FILES : organizes
    AI_CONVERSATIONS ||--o{ AI_MESSAGES : contains
    AI_BUDGET_CONFIG ||--o{ AI_USAGE_LEDGER : enforces
    AUTOMATION_RULES ||--o{ AUTOMATION_EXECUTIONS : triggers
```
