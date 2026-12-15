# LIFE OS V2.0 — GitHub Developer Intelligence

## 1. Permissions & Safety Rules

- **Default Permissions:** Read-only (`read:user`, `repo:status`, `public_repo` or fine-grained GitHub App / PAT with `Metadata: Read`, `Contents: Read`, `Issues: Read`, `Pull requests: Read`, `Actions: Read`).
- **Strict Read-Only Guard:** Backend integration **never** creates commits, pushes code, opens PRs, or merges branches.
- **Privacy Guard:** Private repository source code is **never** sent to external AI providers unless the user explicitly invokes an action like `[Explain Error]` on a selected build log snippet.

---

## 2. Webhook Verification & Replay Protection

Endpoint: `POST /functions/v1/webhook-github`
1. Reads raw body bytes before JSON parsing.
2. Computes HMAC-SHA256 using `GITHUB_WEBHOOK_SECRET` and compares in constant time against `X-Hub-Signature-256` (`sha256=<hex>`). Rejects mismatches with `401 INVALID_WEBHOOK_SIGNATURE`.
3. Checks `X-GitHub-Delivery` UUID against `github_events.delivery_id`; duplicate deliveries return `200 { deduplicated: true }` without re-notifying.

---

## 3. Supported Intelligence Features

- **Connected Repositories (`github_repositories`):** Tracks default branch, last commit timestamp, open issues/PRs count, and inactivity threshold (default 14 days -> triggers inactivity alert).
- **Daily Commits & Coding Streaks:** Aggregates push events and `/api/v2/coding` sessions in `Asia/Kolkata` timezone.
- **GitHub Actions Build Failures:** On `workflow_run` (`conclusion: "failure"`), extracts workflow name, job/step failure reason, and HTML URL -> pushes notification with actions: `[View Logs]`, `[Explain Error]`, `[Open GitHub]`.
- **Release & Milestone Tracking:** Syncs milestones and tags into `projects` progress view.
