# LIFE OS V2.0 — Cost Estimate & Budget Architecture

**Monthly Target Budget:** ₹1,000–₹1,500 maximum (Hard Cap Config: `₹1,500` = `150000` paise)  
**Target Usage:** Personal single-owner daily operation (Aman, Android + Web)

---

## 1. Infrastructure Cost Breakdown (Free-Tier First)

Verified against current 2026 provider tiers:

| Service | Tier | Included Allowance | Expected Personal Usage | Monthly Cost |
| :--- | :--- | :--- | :--- | :--- |
| **Vercel (Frontend PWA)** | Hobby (Free) | Static hosting + CDN | ~1–2 GB/mo | **₹0** |
| **Supabase Database** | Free Tier | 500 MB Postgres, 50K MAU, 5 GB egress | ~15–60 MB DB, <500 MB egress | **₹0** |
| **Supabase Edge Functions** | Free Tier | 500,000 invocations/mo, 100 functions | ~5,000–25,000 invocations/mo | **₹0** |
| **Supabase Storage** | Free Tier | 1 GB private storage (50 MB max/file) | ~100–400 MB receipts/PDFs | **₹0** |
| **Supabase Realtime** | Free Tier | 2M messages/mo, 200 concurrent conns | ~5,000–20,000 messages/mo | **₹0** |
| **`pg_cron` & `pg_net`** | Free Tier | Built-in Postgres extensions | Hourly/daily jobs | **₹0** |
| **Firebase Cloud Messaging (FCM)** | Spark (Free) | Unlimited HTTP v1 notifications | ~300–1,500 pushes/mo | **₹0** |
| **Web Push (VAPID)** | Standard Protocol | Browser push via Edge Function | ~100–500 pushes/mo | **₹0** |
| **Google OAuth & Gmail API** | Standard Free Quota | 1B quota units/day (personal app) | ~500–2,000 units/day | **₹0** |
| **GitHub API & Webhooks** | Free | 5,000 req/hr authenticated | ~100–300 req/day | **₹0** |
| **Total Fixed Infrastructure** | — | — | — | **₹0 / month** |

> [!WARNING]
> **Supabase Free Tier 7-Day Inactivity Pause:** Supabase pauses Free Tier projects after **7 days of zero external API/database traffic**. Normal daily usage by Aman (or a lightweight GitHub Actions / cron health check hitting `/api/v2/health`) keeps the project active without upgrading to Supabase Pro ($25/mo ≈ ₹2,125/mo, which would exceed the ₹1,500 budget).

---

## 2. Variable AI & Automation Budget Allocation (₹1,500 Cap)

Default configurable internal allocation (`ai_budget_config` table):

| Bucket | Monthly Allocation (INR) | Minor Units (Paise) | Purpose & Routing Strategy |
| :--- | :---: | :---: | :--- |
| **AI Reasoning (`reasoning`)** | **₹600** | `60000` | NEXUS AI chat, study/shift planning, project insights |
| **Voice Processing (`voice`)** | **₹200** | `20000` | Hinglish/Hindi voice parsing fallback when on-device STT needs cloud normalization |
| **Document Analysis (`document`)** | **₹150** | `15000` | PDF receipts, college admission circulars, bill extraction |
| **Automation Services (`automation`)** | **₹200** | `20000` | Email classification, GitHub failure explanation |
| **Emergency Reserve (`reserve`)** | **₹350** | `35000` | Overflow buffer only when explicitly unlocked or emergency fallback |
| **Total Monthly Cap** | **₹1,500** | **`150000`** | Enforced server-side before every paid API call |

---

## 3. Model Pricing Reference & Cost-Saving Routing

All pricing is stored in configurable database/config rows (`ai_pricing_config`), **never hardcoded as immutable constants** inside business logic:

| Model Tier (2026 Reference) | Input / 1M Tokens (USD) | Output / 1M Tokens (USD) | ~INR / 1M Output (@ ₹85/USD) | When NEXUS AI Uses It |
| :--- | :---: | :---: | :---: | :--- |
| **Deterministic Rules (Local/SQL)** | $0.00 | $0.00 | ₹0.00 | Expense math, balances, salary, attendance, simple commands (`"Add ₹150 for petrol"`) |
| **Gemini 2.5 Flash-Lite** | ~$0.10 | ~$0.40 | ~₹34.00 | Intent classification, email triage, short summaries |
| **OpenAI GPT-4o-mini** | ~$0.15 | ~$0.60 | ~₹51.00 | Fallback JSON tool calling & Hinglish parsing |
| **OpenAI GPT-5-mini** | ~$0.25 | ~$2.00 | ~₹170.00 | Deeper multi-step reasoning when requested |
| **Gemini Flash (Promotional/Standard)** | ~$0.75–$1.50 | ~$3.75–$7.50 | ~₹319–₹638 | Complex synthesis, long document analysis |

### Practical Personal Usage Estimate
- **70%+ of commands** (`"Add ₹150 for petrol"`, `"How much did I spend today?"`, `"How much salary this month?"`, `"Start 45-minute Python session"`) resolve via **deterministic parser + SQL** at **₹0**.
- Remaining **~300–600 LLM calls/month** on Flash-Lite / mini models with prompt caching and response caching typically cost **₹50–₹250/month**, well inside the **₹1,500** ceiling.

---

## 4. Server-Side Spending Guards

1. **Atomic Reservation (`reserve_ai_budget`)**: Before calling any external LLM API, Postgres locks the user's monthly `ai_budget_ledger` row and reserves the worst-case estimated INR cost (`max_tokens * output_rate`).
2. **Post-Execution Reconciliation (`reconcile_ai_budget`)**: After the provider responds with actual `input_tokens` and `output_tokens`, the ledger refunds unused reserved paise or records exact actual cost.
3. **Threshold Alerts**: Emits internal notification events at **50% (₹750)**, **75% (₹1,125)**, **90% (₹1,350)**, and **100% (₹1,500)**.
4. **Hard Cutoff & Graceful Degradation**: At 100% bucket or total cap (or when `emergency_disable = true`), paid LLM calls return `AI_BUDGET_EXHAUSTED` / switch automatically to deterministic rules and cached responses.

---

## 5. Costs Outside Application-Level Control

The application ledger tracks estimated costs accurately, **but cannot guarantee exact external billing parity** due to:
1. **Provider billing delays & rounding**: OpenAI/Google invoices reconcile asynchronously and may apply minimum per-request rounding.
2. **USD/INR exchange rate fluctuations & card FX markup**: Configured `usd_to_inr_rate` (default `85.00`) may differ from bank settlement rates + 1–3.5% foreign transaction fees.
3. **Taxes (GST)**: 18% GST on digital/cloud services in India is billed by the provider/card issuer on top of USD list prices. *(Recommendation: set `effective_multiplier` = `1.18` in `ai_budget_config` or keep the ₹350 reserve intact to absorb GST + FX).*
4. **Storage / Egress overages**: Uploading >1 GB of large PDFs/videos or >5 GB/month egress on Supabase Free Tier would trigger upgrade prompts or throttling. Enforce 10 MB per-file upload limits and client-side image compression.
5. **External automation hosting**: If self-hosting `n8n`, a free local/Oracle/Render tier keeps cost ₹0; a paid VPS would add ₹400–₹600/mo.
