# Sevam Partner Android

Sevam Partner is the worker-facing Android app for Sevam service professionals such as plumbers, electricians, labourers, house helpers, home cooks, and grooming workers. A restricted in-app admin route supports reviewing partner applications.

This repository contains a native Kotlin/Compose partner app and a Supabase integration that still requires deployment and staging verification. The debug/demo experience is usable, and authenticated private KYC upload, profile/service editing, notification preference persistence, owner-scoped FCM registration, a new-job push webhook, worker-owned support tickets, secure customer OTP issuance, atomic job transitions, job-based earnings summaries, and an audited admin review flow are implemented. This is not yet production-ready: migrations and Edge Functions have not been deployed or verified against a staging project, and bank-transfer payout setup, payout ledger reconciliation, remaining category photos, and push events beyond new job requests are incomplete.

## Current Scope

- Phone OTP login UI with debug-only continue path.
- Worker onboarding UI, including authenticated private KYC uploads (JPG, PNG, PDF; 10 MB limit):
  - basic profile
  - KYC document submission
  - service category selection
  - skills, experience, tools, service area, availability, and work type
  - payout details
  - admin review gate
- Bottom navigation:
  - Home
  - Jobs
  - Earnings
  - Profile
- Debug-only mock job requests, active jobs, completed jobs, earnings, payout history, and support categories.
- Workers cannot go online until approval status is `Approved`.
- Support requests collect a category, subject, and description and use an authenticated worker-scoped API.

## Production Readiness

Do not onboard real workers until the database migrations and Edge Functions are deployed and tested. Bank-transfer payout onboarding, customer-app integration with OTP issuance, payout ledger reconciliation, push delivery configuration and non-job push event sources, and remaining category photos still need external setup or implementation. See `SETUP.md` for required steps.

## Build

```powershell
.\gradlew.bat :app:compileDebugKotlin
.\gradlew.bat :app:testDebugUnitTest
```

## Local Config

Keep machine-specific values in `local.properties`. Do not commit API keys or SDK paths.

```properties
SUPABASE_URL=https://<project>.supabase.co
SUPABASE_ANON_KEY=<anon-key>
```

`SEVAM_API_BASE_URL` is optional. When omitted, the app calls `SUPABASE_URL/functions/v1`.

## Supabase Backend

The additive migration and Edge Functions are under `supabase/`. Phone OTP requires Supabase Auth phone login with Twilio configured in the Supabase dashboard.

Before deploying the hardened job-action and KYC-upload Edge Functions, apply the migrations in timestamp order. See `SETUP.md` for migration-order and existing-project guidance.
