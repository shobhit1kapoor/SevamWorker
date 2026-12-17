# Sevam Partner Architecture

## Android

The `app` module provides phone OTP login, worker onboarding, private KYC
uploads, service selection, payout setup, approval-gated availability, jobs,
earnings, inbox, support and profile management. `core:ui` supplies shared
Compose theme components. `PartnerRepository` separates the remote API from
the debug-only demo experience. Release builds require Supabase configuration.

## Backend

Supabase Auth owns phone sessions. Authenticated Edge Functions perform worker
operations; database functions and triggers enforce atomic transitions, service
eligibility, approval, financial integrity and access restrictions. Existing
customer tables remain shared. Private KYC storage and encrypted bank details
must not be accessed directly by the app.

`partner-profile` manages onboarding and service coverage. Changes to approved
coverage require renewed review. `partner-jobs` lists eligible jobs and
`partner-job-action` handles transitions, including customer OTP verification.
The customer app obtains those OTPs through `customer-job-otp`.

`partner-earnings` reads the earnings ledger. Admin review handles approval,
destination verification and settlement; Cashfree webhook and reconciliation
functions handle configured transfers. `partner-support` and
`partner-support-admin` manage support threads. `partner-inbox` is the durable
notification source; a scheduled push drain delivers FCM alerts.

## Operations

Apply migrations in order, deploy matching functions and Android builds, then
run the database and hosted readiness checks in [SETUP.md](../../SETUP.md).
Local CI does not prove live SMS, payment, push or signed-release delivery.
Provider credentials, scheduler configuration, admin provisioning, privacy
review and staging acceptance are separate launch requirements.
