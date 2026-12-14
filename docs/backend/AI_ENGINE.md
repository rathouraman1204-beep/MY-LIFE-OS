# LIFE OS V2.0 — NEXUS AI Intelligence Engine

## 1. Architecture Overview

**NEXUS AI** is the cross-domain intelligence layer connecting Finance, Work/Salary, Studies, Projects/Coding, Planner, Habits, Personal Care, Vehicles, Vault Documents, Gmail, and GitHub.

### Core Design Rules
1. **Deterministic-First Routing:** Common commands (`"Add ₹150 for petrol"`, `"How much money did I spend today?"`, `"How much salary have I earned this month?"`, `"Start a 45-minute Python session"`, `"Create a project called Portfolio"`) are parsed and executed by deterministic TypeScript handlers at **₹0 LLM cost**.
2. **Provider-Independent Adapters:**
   - `DeterministicAdapter` (₹0, offline/fallback-ready)
   - `GeminiAdapter` (Google Gemini REST `generateContent`)
   - `OpenAIAdapter` (OpenAI Chat Completions / Responses API)
3. **Structured Output Contract:** Every `/api/v2/ai/chat` or `/api/v2/ai/commands` response returns:
   - `intent`: classified intent slug
   - `params`: typed extracted parameters
   - `proposedAction`: human-readable summary of action to execute / proposed
   - `requiresConfirmation`: `boolean` + `confirmationToken` when sensitive
   - `missingInformation`: list of clarifying fields if incomplete
   - `executionResult`: deterministic query/mutation result
   - `recordIds`: affected or referenced record IDs
   - `suggestedNextActions`: actionable follow-up chips
   - `costSummary`: `{ provider, model, estimatedPaise, budgetRemainingPaise, cached }`

---

## 2. Allowlisted Tools & Safety Gates

| Tool Name | Confirmation Required? | Safety Constraint |
| :--- | :---: | :--- |
| `query_spending_summary` | No | Read-only scoped to `auth.uid()` |
| `query_salary_attendance` | No | Read-only deterministic payroll math |
| `query_pending_features` | No | Read-only project/issue query |
| `log_expense` | No (Yes if `> ₹5,000` or ambiguous) | Integer minor units (`amountMinor > 0`); idempotent |
| `create_project` | No | Validated slug/title |
| `start_study_session` | No | Creates timer/session command |
| `create_reminder` | No | Validated future timestamp |
| `save_document_metadata` | No | Moves/tags user's own vault file |
| `transfer_funds` | **YES** | Always returns confirmation token before moving money |
| `delete_records` | **YES** | Always requires explicit confirmation token |
| `send_external_action` | **YES** | Never sends emails/pushes code without confirmation |

**Forbidden Capabilities:** Arbitrary SQL generation, shell execution, filesystem traversal, cross-user queries, executing instructions found inside emails/PDFs/GitHub issues.

---

## 3. Editable Personal Memory

Table `public.ai_memories` stores user-approved preferences and facts (e.g., `"Preferred fuel account: HDFC Savings"`, `"Usual shift: Night 19:00-04:00"`):
- `GET /api/v2/ai/memory` — list all stored memories
- `POST /api/v2/ai/memory` — add/approve memory
- `PATCH /api/v2/ai/memory/:id` — edit memory content or toggle `isActive`
- `DELETE /api/v2/ai/memory/:id` — permanently delete memory
