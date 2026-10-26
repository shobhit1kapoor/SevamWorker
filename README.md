# Sevam Partner Android

Sevam Partner is the worker-facing Android app for Sevam service professionals such as plumbers, electricians, labourers, house helpers, home cooks, and grooming workers.

This milestone is a native Kotlin/Compose partner app with mock fallback and Supabase backend wiring for phone OTP, worker onboarding, jobs, earnings, and support.

## Current Scope

- Phone OTP login UI with debug-only continue path.
- Worker onboarding:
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
- Mock job requests, active jobs, completed jobs, earnings, payout history, and support categories.
- Workers cannot go online until approval status is `Approved`.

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
