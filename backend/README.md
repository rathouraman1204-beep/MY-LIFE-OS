# LIFE OS V2.0 — Isolated Backend Workspace

This directory contains the modular backend domain services, NEXUS AI engine, offline sync V2 engine, notification & geofence processors, billing guard, and automated test suite.

## Commands

```bash
cd backend
npm install
npm run typecheck
npm run test
npm run verify
```

## Notes
- See [the combined V2 rollout guide](../docs/backend/V2-ROLLOUT.md) for the phone app and Supabase. This local server requires an injected authentication verifier and a private encryption key.
- Copy `backend/.env.example` to `backend/.env` for local configuration; never commit `.env`.
