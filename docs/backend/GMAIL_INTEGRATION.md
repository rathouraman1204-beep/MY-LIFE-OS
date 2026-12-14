# LIFE OS V2.0 — Gmail & Google OAuth Integration

## 1. Least-Privilege Permissions & Verification Reality

- **Sign-In Scope (`Supabase Auth Google OAuth`):** `openid email profile` (used only for authentication).
- **Gmail Sync Scope (`integration_connections` separate incremental OAuth):** `https://www.googleapis.com/auth/gmail.readonly` **only** by default.
- **Zero Auto-Mutation Policy:** Never send, delete, archive, or label emails without explicit user approval. Never auto-insert transactions directly into `transactions` without user confirmation (`[Add Expense] [Ignore]`).

### Google Cloud Personal-Use Setup & Verification Notes
- **Testing Mode (Unverified Personal App):**
  - Keep OAuth Consent Screen in **External -> Testing** and add Aman's Gmail address as a **Test User**.
  - **Important Limitation:** Google expires refresh tokens issued in "Testing" mode after **7 days**. To avoid weekly re-auth, either:
    1. Keep the app in **Testing** and re-authorize weekly (free, zero Google security review), **OR**
    2. Use Google Workspace Internal mode (if Workspace account), **OR**
    3. Use restricted personal Gmail App Password / IMAP / Google Cloud verification (note: `gmail.readonly` is a Restricted Scope requiring CASA Tier 2 audit for public production verification, which exceeds a personal budget—so **Testing Mode + Test User** or **forwarding selected bank/college emails to a dedicated filter** is the practical personal setup).

---

## 2. Incremental Sync & Proposal Workflow

1. **Token Storage:** Access & refresh tokens encrypted via AES-256-GCM (`TOKEN_ENCRYPTION_KEY`) in `integration_connections`.
2. **Incremental Pull:** Stores `historyId` in `integration_connections.metadata` and queries `users.messages.list` / `users.history.list` with targeted query filters (`salary OR credited OR UPI OR debited OR EMI OR subscription OR admission OR exam`).
3. **Deterministic Parsers First:** Regex/heuristic extractors detect:
   - UPI / Bank debits & mobile recharges (`₹249` -> proposed expense `[Add Expense] [Ignore]`)
   - Salary credit alerts
   - EMI & subscription renewals
   - College admission & exam deadlines
4. **Duplicate Prevention:** Generates `importHash` from `(date, amountMinor, merchant/description)` and checks both `transactions.import_hash` and `email_triage_items.gmail_message_id` before proposing.
5. **Revoke & Disconnect (`POST /api/v2/integrations/gmail/disconnect`):** Calls Google's `oauth2.googleapis.com/revoke` endpoint, deletes encrypted tokens, and marks connection `revoked`.
