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
- Frontend (`src/`) and Android (`android/`) remain untouched.
- Copy `backend/.env.example` to `backend/.env` for local configuration; never commit `.env`.
