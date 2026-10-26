# Sevam Partner Architecture

The first Sevam Partner milestone is intentionally small:

- `app`: partner app shell, auth mock, onboarding, jobs, earnings, profile, and mock worker state.
- `core:ui`: shared Sevam Material theme and reusable UI primitives.

Worker-specific flows run through `PartnerRepository`. The app keeps mock fallback for debug/development, and the remote path targets Supabase Edge Functions when `SUPABASE_URL` and `SUPABASE_ANON_KEY` are configured.

## Backend Integration Targets

The Supabase backend lives in `supabase/`:

- `migrations/202606080001_partner_backend.sql` adds partner fields/tables without replacing the customer schema.
- `functions/partner-profile` reads and updates worker profile, onboarding, KYC, services, payout, and online state.
- `functions/partner-jobs` returns request, active, and completed jobs for an approved worker.
- `functions/partner-job-action` handles accept, reject, progress, start, and complete actions.
- `functions/partner-earnings` returns summary and completed earning rows.
- `functions/partner-support` creates a worker support ticket.

Phone login uses Supabase Auth phone OTP. Supabase must be configured with Twilio for SMS delivery before real OTP login will work.
