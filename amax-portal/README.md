# AMAX Portal

Responsive management portal for the AMAX owner account.

It signs in with the staging Supabase project and reads `life_os_records` through the owner session. Server routes keep the access token in an httpOnly cookie. The service-role key is not used.

## Run

```bash
cd amax-portal
SUPABASE_ANON_KEY=... npm run dev
```

The public anon key is the same client key used by AMAX V3. Do not put a service-role key in this app.
