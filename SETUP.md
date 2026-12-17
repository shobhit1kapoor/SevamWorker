# Sevam Partner Setup

## Requirements

- Android Studio stable
- Android SDK API 35
- Java 21 or Android Studio bundled JBR

## Local File

Create `local.properties` locally if needed:

```properties
sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
SUPABASE_URL=https://<project>.supabase.co
SUPABASE_ANON_KEY=<anon-key>
```

Do not commit `local.properties`.

`SEVAM_API_BASE_URL` is optional. If it is not set, the app calls Supabase Edge Functions at `SUPABASE_URL/functions/v1`.

## Release Signing

The release variant uses the configured keystore when all four signing values are available. Keep these values in ignored `local.properties` or inject them as CI environment variables; never commit a keystore or signing password:

```properties
SEVAM_RELEASE_STORE_FILE=C:/secure/path/sevam-upload.jks
SEVAM_RELEASE_STORE_PASSWORD=<store-password>
SEVAM_RELEASE_KEY_ALIAS=<key-alias>
SEVAM_RELEASE_KEY_PASSWORD=<key-password>
SEVAM_REQUIRE_RELEASE_SIGNING=true
```

Release signing is required by default; Gradle fails when the keystore configuration is incomplete or the file is missing. Set `SEVAM_REQUIRE_RELEASE_SIGNING=false` only for local unsigned QA builds; never distribute those APKs.

Release builds also require an HTTPS Supabase URL and an anon or publishable key. The build rejects service-role JWTs. This checks configuration format only; verify connectivity and the key against staging before distribution.

Release builds require `app/google-services.json` for job notifications. Any custom `SEVAM_API_BASE_URL` must use HTTPS. Debug builds can run without Firebase.

## Commands

```powershell
.\gradlew.bat :app:compileDebugKotlin
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:installDebug
```

GitHub Actions runs Android tests, lint and a debug build, Deno checks, and each SQL regression test in a separate disposable database. The workflow does not use production credentials or deploy anything.

The Partner checks run uploads a debug APK as a GitHub Actions artifact for 14 days. It uses no production credentials and is not a store release.

For a signed store bundle, configure a protected GitHub `production` environment and its required reviewers. Add environment secrets `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, and `FIREBASE_CONFIG_BASE64`. Encode the upload keystore and Android `google-services.json` in the respective base64 secrets (the Firebase file must match `com.sevam.partner`). Keep the original keystore in secure storage. Run **Signed partner release** manually from `main` after staging verification. Enter a version code greater than every previous Play release and a display version such as `1.1.0`. Local builds also accept `SEVAM_VERSION_CODE` and `SEVAM_VERSION_NAME`. It produces an AAB artifact, not a Play Store deployment. Restrict access to release artifacts.

## Development Login

Use the debug shortcuts while worker backend auth is not connected or while Twilio SMS is not configured.

## Supabase Backend

See [the production schema audit](docs/production-schema-audit.md) for observed
hosted schema differences and a potential anonymous access exposure requiring
owner review before rollout.

The customer booking writer must populate `jobs.serviceName` with the exact
selected partner catalog skill and `jobs.city` and `jobs.area` with structured
locality values on creation. Migration `202612160042_shared_job_metadata.sql`
adds nullable columns and rejects partially populated metadata. Keep the existing
address and description; do not derive service or locality from free text.
It also supplies missing database ID defaults for partner-created worker profiles
and booking assignments when Prisma has been generating those IDs client-side.
Legacy jobs without metadata remain ineligible for partner matching. The current
customer writer in `sevam-web` does not yet supply these fields. Coordinate its
deployment and catalog mapping before accepting live bookings.

The referenced `sevam-web` repository uses its own cookie JWT sessions and
Prisma user IDs, not Supabase Auth sessions. Sharing its database alone does
not establish a shared identity. Use the operator-controlled partner link below
or migrate customer authentication and reconcile existing IDs and phone uniqueness.
Do not treat a phone number supplied by a client as proof
of ownership. Customer job OTP issuance also requires a verified Supabase user
mapped to the job's customer ID. The customer writer must choose a supported
`JobType` and exact catalog skill; some partner categories have no equivalent
in the current customer enum and require a coordinated schema/product change.
Migration `202612160043_identity_collision_guard.sql` rejects partner bootstrap
when the verified phone belongs to a different existing user ID. It does not
merge accounts. Migration `202612160054_partner_identity_links.sql` adds an
operator-only link for these cases. Independently verify ownership of both the
existing customer account and the signed-in Supabase phone account through
your support identity-verification procedure. Then, in the trusted SQL Editor:

```sql
select public.partner_link_verified_identity(
  '<supabase-auth-uuid>'::uuid, '<existing-users-id>', '<verification-ticket-reference>'
);
```

The function also requires a confirmed matching phone and rejects suspended or
conflicting identities. Never expose this function to clients or link by phone
alone. Retry partner login afterward. Partner Edge Functions resolve the link;
direct client table access remains restricted to the original UUID and is not
the supported access path for linked accounts. Existing customer IDs and roles
are preserved. Escalate conflicting existing profiles for manual reconciliation.
Migration `202612160044_enforce_account_suspension.sql` also blocks suspended
accounts from partner APIs and restricts direct access to partner data. The
customer backend must independently enforce the same suspension policy.

Apply `202612160041_unicode_location_matching.sql` to align Indian-language
location matching in the API and database acceptance guard before deploying
the updated jobs and push functions.

Apply `202612160039_additional_partner_services.sql` before deploying the updated
profile, jobs, push and admin-review functions and Android app. Workers can add
skills from other categories in Your services. Changes require admin review
before going online again; active jobs must be completed first.

The partner database migrations are ordered in `supabase/migrations/`. Migration `202606080002_partner_backend_retry.sql` is data-preserving and safe to re-run; it must not drop partner tables. The December 15 migrations add atomic job actions, private KYC storage and metadata writes, earnings and today's-job aggregates, audited admin review, persisted notification preferences, core RLS hardening, worker-owned support tickets, transactional profile saves, owner-scoped push-token storage, and category/location checks on job acceptance.

If you already ran the first two partner SQL scripts manually in Supabase, review and run the `202612150001` through `202612150015` migrations in the SQL Editor before deploying the updated functions. Do not run an unreviewed `supabase db push` against a project whose migration history was maintained manually; reconcile migration history first. For a new project, apply the migration files in timestamp order.

Migration `202612150009_core_rls_hardening.sql` enables RLS across core and sensitive tables, scopes users/workers/jobs/assignments to their authenticated participant, makes the service catalog read-only, and blocks direct client writes to server-managed tables. Migration `202612150010_online_accept_guard.sql` also enforces the online gate at the database transition boundary. Migration `202612150011_partner_support_tickets.sql` adds worker-owned support tickets without reusing the customer support schema. The partner app uses authenticated Edge Functions for those writes. The current customer Android repository is an architecture baseline; before using it against this hardened schema, move any direct reads/writes of private customer, payment, notification, and support tables behind authenticated Edge Functions or add narrowly scoped policies after reviewing its exact query paths.

Migration `202612150012_atomic_partner_profile_save.sql` installs `partner_update_profile_atomic` and the worker `workPreferences` JSON field. The `partner-profile` function uses it to save user, worker, service, work setup, KYC metadata, and UPI payout changes in one transaction. Migration `202612150013_partner_push_tokens.sql` adds owner-scoped device-token storage. Migration `202612150014_job_accept_eligibility.sql` enforces worker category, selected service, city, and service-area eligibility at the database assignment boundary. Apply migrations in timestamp order before deploying the functions. Work setup retains exact selected skill names, experience, tools, service area, availability, and preferred work types.

The customer-side job writer must populate supported `jobs.type`, `jobs.serviceName`, `jobs.city`, and `jobs.area` values. Requests without a usable location are intentionally hidden from workers and rejected on acceptance; keep category/service labels aligned with the mappings in `supabase/functions/_shared/partner_push.ts`.

Migration `202612150015` also requires a named service matching an active worker service at acceptance. Notification opt-out does not hide eligible jobs. The disposable PostgreSQL regression test is in `supabase/tests/selected_service_guard.sql`; run it only against a fresh test database as a superuser.

Migration `202612150016` adds the private partner inbox and event triggers. Deploy `partner-inbox` after applying it. Completed job history is paginated by `partner-jobs` using completion time; earnings cards describe completed work, not confirmed payouts.

Apply `202612160001_lock_reviewed_kyc.sql` before deploying the updated `partner-kyc-upload` function. It prevents document replacement during review and after approval. Rejected applicants can replace documents and resubmit. Test the lock in a disposable database with `supabase/tests/kyc_lock.sql`.

Apply `202612160002` and `202612160003` before deploying updated functions. They preserve existing shared account roles and serialize partner profile creation for each authenticated phone identity. The disposable bootstrap test is in `supabase/tests/account_bootstrap.sql`.

Apply `202612160004_partner_support_threads.sql` and deploy both `partner-support` and `partner-support-admin` to enable private support conversations. Reviewers must be provisioned in `partner_admins`. The ownership and status checks are covered by `supabase/tests/support_threads.sql` in a disposable database.

Apply `202612160005_preserve_role_on_profile_save.sql` to prevent partner profile edits from changing an existing shared account's role. The disposable regression test is `supabase/tests/profile_role_preservation.sql`.

Apply `202612160006_otp_extension_search_path.sql` so OTP hashing resolves pgcrypto when installed in Supabase's `extensions` schema. The disposable `supabase/tests/otp_extensions.sql` exercises issuance, invalid codes, start and completion with pgcrypto installed there.

Apply `202612160007_admin_category_identifier.sql` to repair approval on existing deployments. The CI test `supabase/tests/migration_chain.sql` runs the full migration sequence against a synthetic shared schema and exercises onboarding, approval, job OTPs, earnings and inbox events. It is not a substitute for testing against the actual customer schema in staging.

Apply `202612160008_failed_otp_delivery.sql` before deploying `customer-job-otp`. Failed SMS requests invalidate only the matching code; daily request counts still apply. The disposable OTP test covers stale cleanup and retry.

Apply `202612160009_lock_profile_during_review.sql` before deploying `partner-profile`. Profile edits are paused while an application is under review; the reviewer must approve or reject it first. Rejected applications can be edited and resubmitted.

Apply `202612160010_kyc_identity_type_binding.sql` before deploying KYC and profile functions. Only uploading an identity document can change the stored identity type.

Apply `202612160011_partner_availability_lease.sql` before deploying the updated profile, jobs, and push functions and Android app together. Going online grants a one-hour availability lease, renewable for at most eight hours per opt-in. The foreground app renews it every ten minutes and Android WorkManager attempts renewal every fifteen minutes in the background. Existing online flags without a lease are reset to offline. Android may defer background work; after expiry, workers must opt in again, and assigned jobs remain accessible.

Apply `202612160012_partner_earnings_ledger.sql` before deploying the updated jobs, earnings and job-action functions. No default split is installed. After business approval, insert the agreed worker share in basis points into `partner_earning_policy` as a server administrator. Acceptance is blocked until configured. Existing assigned jobs require an explicitly reconciled `partner_job_earnings` row with their agreed rate before completion; historical completed jobs are not automatically booked. Reconcile history and refunds separately before using these totals for settlement. The ledger records earned amounts, not disbursed funds.

Apply `202612160013_partner_settlement_reconciliation.sql` before deploying `partner-earnings`. After independently verifying a successful provider transfer, a trusted server can call `partner_record_settlement(job_id, provider, reference, amount)`. This records an idempotent full settlement; it does not initiate a transfer. Partial payments, reversals and provider webhook verification require a provider-specific integration before production disbursements.

Apply `202612160014_partner_account_closure.sql` before deploying `partner-profile`. Workers can request or cancel closure when no jobs are active; a request takes them offline and blocks going online. This is a review queue, not deletion. Operators must establish a retention and shared-customer-identity policy, process requests, remove eligible personal data and mark reviewed requests before launching account deletion. Do not delete shared auth users blindly.

Apply `202612160015_partner_closure_review.sql` before deploying `partner-admin-review`. Super admins can view closure requests and record a review outcome. Recording a review does not erase data; complete the approved retention and identity procedure first.

Apply `202612160016_settlement_review_audit.sql` before deploying the updated admin function. Super admins can record externally verified transfers from the settlement queue. The later Cashfree integration can also initiate configured transfers and verify provider status as described below.

Apply `202612160017_kyc_retention_cleanup.sql` and deploy `partner-kyc-cleanup`. Schedule authenticated POST calls from a trusted server using the service-role credential to drain obsolete private KYC files. Never expose that credential to Android. This only removes replaced or deleted documents; retention of current documents needs a separate approved policy.

Apply `202612160018_partner_privacy_purge.sql` before deploying updated profile, KYC and admin functions. Super admins can explicitly purge partner-only KYC, payout and service data after closure review and retention checks. Active jobs and unsettled ledger entries block purge. Shared customer/auth identity and financial records are retained. Run the KYC cleanup job to remove queued private files; additional legal retention and shared-account erasure procedures remain operator responsibilities.

Supabase supplies `SUPABASE_URL`, `SUPABASE_ANON_KEY` and
`SUPABASE_SERVICE_ROLE_KEY` to hosted Edge Functions automatically. Do not
attempt to set these reserved names with `supabase secrets set`. After applying
the migrations to staging, deploy the following functions:

```powershell
supabase functions deploy partner-profile
supabase functions deploy partner-kyc-upload
supabase functions deploy partner-jobs
supabase functions deploy partner-job-action
supabase functions deploy partner-earnings
supabase functions deploy partner-support
supabase functions deploy partner-support-admin
supabase functions deploy customer-job-otp
supabase functions deploy partner-admin-review
supabase functions deploy partner-device-token
supabase functions deploy partner-inbox
supabase functions deploy partner-push --no-verify-jwt
supabase functions deploy partner-push-drain --no-verify-jwt
    supabase functions deploy partner-kyc-cleanup --no-verify-jwt
supabase functions deploy partner-cashfree-webhook --no-verify-jwt
supabase functions deploy partner-cashfree-reconcile --no-verify-jwt
```

Deploy only to the explicitly selected staging project first. Confirm the linked
project reference before each deployment. The functions with JWT gateway
verification disabled above authenticate their own webhook or scheduler secrets;
never disable verification for worker-facing endpoints.

### Protected staging deployment

The staging project was initialized from the pinned customer schema and partner
migrations were applied. No production records were copied. The bootstrap mode
generates the pinned schema and requires an empty public schema and exact target
confirmation; it is not a reset operation. The migration runner in
`scripts/apply-staging-migrations.mjs` is for the initial staging setup only.
Use the protected workflow for subsequent deployments.

Hosted anonymous-access checks passed on staging. Phone authentication and the
Cashfree webhook require provider configuration. Phone sign-in is enabled on
staging, but real SMS delivery is not verified. The synthetic staging smoke
(`scripts/test-hosted-staging.mjs`) creates temporary phone-confirmed password
sessions, checks bootstrap, private KYC uploads, review, approval, availability
and isolation, and deletes its own records and uploaded objects.
It requires the exact staging reference, confirmation and staging credentials
in the process environment. It does not verify OTP delivery. Run only against
the designated staging project; inspect cleanup on failure.

`supabase/tests/hosted_job_lifecycle.sql` exercises quoted acceptance, travel,
arrival, invalid and valid customer OTPs, completion and earnings in a rolled-back
subtransaction. Execute it as a single SQL request on staging only. It tests the
database lifecycle, not SMS delivery or the customer app's live booking writer.

Configure a staging SMS provider with
rotated credentials and a compliant sender, and use Cashfree sandbox credentials
before testing payouts. Configure FCM and scheduled jobs separately. Verify a
real OTP login, admin review, job lifecycle and sandbox settlement before rollout.

The **Partner staging deployment** GitHub Actions workflow supports preview and
apply. Create a separate Supabase staging project with the shared customer
schema and matching migration history first. In the GitHub `staging` environment,
set variable `SUPABASE_PROJECT_REF` and secrets `SUPABASE_ACCESS_TOKEN` and
`SUPABASE_DB_PASSWORD`. Use a scoped token where available and require environment
reviewers. The original project reference is explicitly rejected by the script.

Run the workflow with `preview` and inspect the proposed migrations. Back up the
staging database and resolve history mismatches before running `apply` with the
exact staging reference. Apply previews again, pushes migrations and deploys
functions; a partial failure requires inspecting the remote migration/function
state before retrying. This does not configure Auth, SMS, FCM, scheduled jobs or
Cashfree. Configure those separately with staging credentials, then run the
hosted readiness checks and authenticated staging tests below. Never use this
workflow for production.

Run **Partner staging authenticated smoke** after deployment. In the protected
`staging` environment set `SUPABASE_ANON_KEY`, `STAGING_USER_A_TOKEN` and
`STAGING_USER_B_TOKEN` as secrets, and `STAGING_USER_B_TICKET_ID` as a variable.
Use two distinct, verified staging phone accounts and a support ticket owned by
account B. Tokens are short-lived; obtain them through normal staging sign-in,
never paste them into chat or commit them. Profile reads may bootstrap worker
profiles. The test checks profile identity, jobs, earnings, inbox, support and
cross-account denial. It does not test job mutations, SMS delivery or payouts.

## Job Push Notifications

Apply `202612160032_rejected_job_accept_guard.sql` to prevent accepting a previously rejected job through direct API calls.

Apply `202612160031_push_rejection_lookup.sql` before deploying `partner-push`. Push dispatch excludes workers who already rejected the job.

For durable delivery, apply `202612160025_partner_push_outbox.sql` and deploy `partner-push-drain` with `--no-verify-jwt`. Schedule POST requests to its function URL from a trusted scheduler with `x-sevam-webhook-secret` set to `PARTNER_PUSH_WEBHOOK_SECRET`. Each invocation claims up to five events; monitor backlog and dead-letter rows in `partner_push_outbox`. Disable the direct job/inbox webhooks when using the drain to avoid duplicate delivery. Retries can still duplicate alerts after partial delivery; the inbox remains authoritative.

For Android builds, register package `com.sevam.partner` in your Firebase project, download `google-services.json`, and place it at `app/google-services.json`. That local file is ignored by Git; the Google Services plugin is applied only when it exists. Android 13+ asks for notification permission when an approved worker goes online.

In Supabase Edge Function secrets, configure `FCM_PROJECT_ID`, `FCM_SERVICE_ACCOUNT_EMAIL`, `FCM_SERVICE_ACCOUNT_PRIVATE_KEY`, and a randomly generated `PARTNER_PUSH_WEBHOOK_SECRET`. Grant the Firebase service account permission to send FCM messages. Never put the service-account private key in Android or commit it.

Prefer the scheduled outbox drain above. Deploy `partner-push` with JWT verification disabled and set `PARTNER_PUSH_WEBHOOK_SECRET` for both functions. Direct database webhooks for `public.jobs` and `public.partner_inbox` are a legacy alternative; do not enable them alongside the drain. Job alerts require an approved, online worker with matching category, service, location, and enabled `jobRequests` preferences. Inbox pushes cover review and job updates and recorded payouts, subject to their respective preferences. Push content is generic; details require opening the authenticated app.

Apply migrations `202612160019` through `202612160021` before deploying the updated push and admin functions. Super admins can publish announcements to approved partners who opted into offers. Verify job and inbox delivery in staging with a real FCM device. Retries may duplicate push alerts; the inbox is the durable source of truth.

Configure Supabase Auth phone login with Twilio in the Supabase dashboard before testing real OTP.

### Scheduled maintenance

The `Partner maintenance` GitHub workflow runs every 5 minutes on `main` only
when repository variable `PARTNER_MAINTENANCE_ENABLED=true`. Configure the
protected production environment secrets `PARTNER_PROJECT_REF`,
`PARTNER_PUSH_WEBHOOK_SECRET` and `SUPABASE_SERVICE_ROLE_KEY` first. The push
secret must match the Edge secret. Enable `PARTNER_RECONCILE_ENABLED=true` and
add `CASHFREE_RECONCILE_SECRET` only after Cashfree is configured and tested.
The workflow also supports manual dispatch on `main`. Monitor failed runs and
the push, KYC and payout queues; GitHub schedules can be delayed or disabled.
The workflow calls the service-only `partner_operations_health()` RPC and fails
on dead pushes, pushes overdue by 30 minutes, KYC cleanup older than two hours,
or production payout exceptions. Its logs contain aggregate counts only. Review
and resolve affected records in a trusted operator session; do not blindly retry
financial transfers. Configure GitHub Actions failure notifications for operators.
For stricter delivery guarantees, use a monitored dedicated scheduler instead.
Do not run multiple schedulers without reviewing overlap and rate limits.

For the existing customer web app, integrate the signed server action described in
[`docs/integrations/customer-otp-bridge.md`](docs/integrations/customer-otp-bridge.md).
Customers using Supabase Auth can instead call `customer-job-otp` with
`{ "jobId": "...", "kind": "START" | "COMPLETION" }` and their access token
if their database IDs match. Configure `TWILIO_ACCOUNT_SID`,
`TWILIO_AUTH_TOKEN`, and `TWILIO_MESSAGING_SERVICE_SID` as Edge Function
secrets after rotating the credentials previously shared in chat. Never put these
values in Android config.

Provision the first review administrator manually only after that person has signed in and has an `auth.users` row. In the SQL Editor, insert that exact UUID into `public.partner_admins` with role `SUPER_ADMIN`; do not make admin provisioning public or expose the service-role key. `partner-admin-review` then supports authenticated `GET` of pending workers (including 5-minute private document links) and `POST` `{ "workerId": "...", "decision": "APPROVED" | "REJECTED", "reason": "..." }`. Rejection requires a reason; decisions are audited in `partner_admin_reviews`.

The `.env.supabase.example` file lists local tooling and Edge Function configuration names. Keep actual values in the ignored `.env.supabase.local` or your secret manager. The Twilio Auth provider configuration belongs in Supabase Auth settings; the separate `TWILIO_*` Edge Function secrets are needed by `customer-job-otp` only. Do not upload the entire local file as Edge Function secrets: Supabase reserves `SUPABASE_*` names and supplies its own runtime values.

## Production Readiness Gate

Migration `202612160051_release_unstarted_agreement.sql` archives unstarted
agreements on cancellation or requeue, preserving the assignment snapshot.
Requeued jobs exclude the releasing worker. Completed work still requires
financial reconciliation; review cancellation compensation policy separately.

Migration `202612160050_partner_transition_guard.sql` blocks legacy direct
acceptance for partner workers and direct start/completion for partner ledger
jobs. Deploy with the updated functions; customer and legacy worker routes must
use the partner APIs for these transitions. The database session flag is an
internal coordination mechanism, not a substitute for database access controls.

The CI migration check generates SQL from the pinned customer Prisma schema
and applies the full partner migration chain to a disposable PostgreSQL
container. The shared schedule migration adds nullable `jobs.scheduledAt`;
legacy bookings remain unscheduled. Coordinate this column with the customer
deployment and inspect the hosted schema before applying migrations.

Deploy migration `202612160048_accept_quote.sql`, the updated
`partner-job-action` and job/earnings functions, and the updated Android app
together. Acceptance now requires the exact price and commission basis points
from the displayed request. Older apps cannot accept jobs until upgraded.
If the quote changes, refresh and review it before accepting again.

### Explicit job location sharing

Apply `202612160064_partner_job_location.sql` before deploying
`partner-job-location` and the matching customer tracking update. The worker
can share one fresh location fix from an active job after granting foreground
permission. There is no background tracking. The customer polls authorized
job details; coordinates expire from the response after two minutes. Remove
the old public broadcast publisher and subscriber together. Migration
`202612160065_location_retention.sql` clears coordinates on completion or
reassignment and expires abandoned coordinates after 24 hours through the
scheduled `partner-kyc-cleanup` function. Verify the scheduler is running and
review this retention period with the privacy owner before launch.
Dedicated staging also has the hourly `partner-location-retention` pg_cron job
installed using `scripts/schedule-staging-location-retention.mjs`. Verify its
execution in `cron.job_run_details`. Do not run a second retention scheduler in
production without reviewing the maintenance configuration.

After applying all migrations through `202612160064_partner_job_location.sql`, run
`select public.partner_readiness_report();` in the trusted SQL Editor. Confirm
all boolean fields are true, including the approved earnings policy and
super-admin provisioning. This checks selected database objects, not the full
migration history, provider configuration, or live delivery. Compare migration
history separately and complete the staging tests below.

Alternatively, on a trusted operator machine, inject `SUPABASE_URL` and
`SUPABASE_SERVICE_ROLE_KEY` from your secret manager and run
`node scripts/check-database-readiness.mjs`. Never put the service key in
Android configuration or a public CI job. The command exits nonzero for missing
checks or an unavailable endpoint and prints no credential values.

The signed-release workflow checks the hosted Auth provider and anonymous
access controls before building. Configure `SUPABASE_URL` and
`SUPABASE_ANON_KEY` in the GitHub `production` environment. The protected
release job also requires `SUPABASE_SERVICE_ROLE_KEY` for the read-only database
readiness RPC. Restrict this environment to reviewed main-branch workflows;
the key is privileged and must never be passed to the Android build or logs.
The release job also needs a protected `SUPABASE_ACCESS_TOKEN` to read the
project's Auth configuration through the management API. Use the least-privileged
available token. The check requires Twilio, six-digit OTP, no auto-confirm,
no test OTP and no custom SMS hook. It does not send an SMS or verify delivery.
Use this check on staging before attempting a real phone login.

Deploy `partner-provider-readiness` with JWT gateway verification disabled.
The function requires the server-only service credential and returns only
configuration booleans. The release workflow checks Twilio customer SMS,
the customer bridge secret, FCM and push secrets, bank encryption and
explicitly enabled production Cashfree and reconciliation configuration.
This is a presence check, not proof of valid credentials, successful delivery,
customer-side configuration or financial approval. Verify those independently
in staging and obtain operator sign-off before enabling production.
The release workflow also compares the Android package's Firebase project ID
with the server FCM project ID before building the signed bundle.
These checks do not replace authenticated staging, SMS, push, or payout tests.

The customer booking integration reads approved INR prices from the private
`partner_service_rates` table. An operator must populate each canonical
`(job_type, service_name)` with a positive integer amount after business approval.
No default prices are installed. The readiness report checks the complete catalog;
unpriced services cannot be booked. Update rates only through a trusted operator
connection. Deploy the matching customer integration before enabling bookings.
Super admins can maintain prices in Partner review > Service pricing. Each change
requires an approval reference or reason and records the old and new amounts,
actor and timestamp in `partner_rate_audit`. The rate editor does not approve
business pricing on its own. Deploy the updated `partner-admin-review` function
and Android app after the migration.
Super admins can configure the worker share in Partner review > Worker commission.
The percentage is stored as basis points with an audited approval reason. Changes
apply only to new acceptances; existing agreements retain their recorded share.

Migration `202612160058_worker_release.sql` enables workers to release an
accepted, not-started job with a reason. The agreement is archived, OTPs are
invalidated, and the worker is excluded from reclaiming it. Started jobs require
support intervention. Deploy `partner-job-action` and the matching Android app.

Apply `202612160037_strict_job_approval.sql` before deploying `partner-jobs`.
New assignments require both `isApproved = true` and `approvalStatus = APPROVED`.
Resolve inconsistent legacy worker records through the review process rather
than changing flags in bulk.

Deploy the updated Android app and `partner-push` together for data-only FCM
delivery. The app checks for a local session before displaying alerts and clears
its notifications on logout. Pushes also carry the intended Auth user ID;
the app suppresses alerts for a different signed-in account. Deploy the app
and function together: older pushes without a recipient are suppressed.
Android may delay or suppress background delivery;
the authenticated inbox remains the source of truth. Older app versions may
display data-only messages with their fallback text.

Apply `202612160036_kyc_notice_acknowledgements.sql` before deploying
`partner-kyc-upload` and the updated Android app. Uploads require the current
notice acknowledgement version; the server records it per document attempt.
The notice is not a substitute for a legally reviewed privacy policy, retention
schedule, and lawful basis. Have your privacy team approve the notice and
document choices before collecting real identity data. Closure purge removes
these acknowledgement records alongside partner KYC data.

Sensitive onboarding, OTP, profile editing, payout and admin screens use Android's
secure window flag. This prevents normal screenshots and recent-app previews
while those screens are displayed. Documents opened in an external browser
are outside the app's control; reviewers must use a managed, trusted device.

### Bank payout details

Apply `202612160035_settlement_queue_pagination.sql` before deploying the
updated admin review function. The settlement queue can load older entries
without hiding unpaid jobs beyond the first 100.

Apply `202612160033_partner_bank_details.sql` before deploying `partner-profile` and
`partner-admin-review`. Configure a server-only `PARTNER_BANK_ENCRYPTION_KEY` Edge
secret containing 32 cryptographically random bytes encoded as base64. Back it up
in a secret manager; losing it makes stored account numbers unreadable. Plan a
versioned re-encryption before rotating it. Never put it in Android or Git.

Bank account numbers are encrypted with AES-GCM; only super admins can reveal
them, with an access audit. Independently verify ownership before marking a
destination verified. Apply `202612160034_cashfree_bank_transfers.sql` before
deploying the Cashfree functions. Bank transfers snapshot the encrypted account
and IFSC at reservation time; reconciliation checks the returned destination.
Keep the encryption key available for unresolved transfers. Manual settlement
remains available for independently verified external payments.

After deploying to staging, set `SUPABASE_URL` and `SUPABASE_ANON_KEY` in your shell and run
`node scripts/check-hosted-backend.mjs`. This read-only preflight checks phone auth configuration and
anonymous rejection by deployed partner functions. It does not prove SMS delivery, migration parity,
authenticated workflows, or payout readiness; verify those separately. Never use a service-role key.

The current repository is not a production deployment. Complete and verify these items before inviting workers:

- Install Deno and Supabase CLI, type-check all Edge Functions, apply migrations to a staging project, then run the RLS and job-transition tests there.
- Confirm the customer application's direct table access has been replaced by authenticated APIs where migration `202612150009` intentionally denies client access to private tables.
- Deploy all Edge Functions and configure phone OTP with an India-compliant Twilio sender/template (including DLT registration where required).
- Validate private Storage KYC uploads and admin access. The app now uploads JPG, PNG, or PDF documents through the authenticated `partner-kyc-upload` function; it does not grant clients direct bucket access.
- Integrate the customer app with `customer-job-otp`; the backend now rate-limits requests, stores only salted hashes, sends SMS, and validates the code in the atomic worker transition.
- Activate and verify the configured payout provider for the intended bank or UPI destination. Bank details are encrypted server-side; production transfers require the explicit Cashfree production gates below.
- Verify the earnings and settlement ledgers against payment/refund records with finance. Dashboard earnings are not proof of disbursement; reconcile provider transfers and reversals separately.
- Approve and configure the worker/platform split in `partner_earning_policy` before accepting live jobs. Reconcile historical jobs and settlement separately.
- Bootstrap an admin after that person signs in; the in-app review route, authenticated API, short-lived private document links, atomic approval/rejection gate, and audit log are implemented. Confirm the admin flow using a dedicated reviewer account in staging.
- Confirm worker-owned support ticket creation and retrieval with two partner accounts; tickets must remain isolated by worker.
- Review category artwork before release. All ten categories now have bundled images; seven are generated illustrations in a photographic style. Confirm rights to the three previously supplied images.
- The FCM new-job and inbox push paths require Firebase and the scheduled drain described above (or the legacy webhooks). Verify delivery on a real device, including opt-in announcements.
- Run end-to-end tests on staging with real OTP, onboarding, approval, job lifecycle, and payout data before production rollout.
- Configure the Android upload keystore in ignored `local.properties` or CI secrets and build a signed release. `assembleRelease` without signing settings produces an unsigned APK and must not be distributed.

The Supabase service-role key must only be configured as a server-side Edge Function secret; it must never be placed in Android configuration or committed. Credentials previously pasted into chat (including Twilio credentials and a service-role credential) should be revoked and rotated before any further use.

## Payout Provider Recommendation

### Cashfree UPI integration

Apply `202612160026_payout_lock_order.sql` before enabling payout reconciliation. It serializes transfer updates with reservations using the same earning-first lock order.

Apply `202612160024_partner_material_change_review.sql` before deploying the updated profile function. Changes to approved service coverage require renewed review and are blocked while jobs are active.

Apply `202612160027_normalize_review_services.sql` after that migration. Reordering or duplicating the same selected services does not revoke approval.

Apply `202612160028_require_full_service_phrase.sql` before deploying the updated jobs and push functions. Generic job names no longer qualify for a more specific selected skill.

Apply `202612160029_service_phrase_boundaries.sql` next to prevent partial-word matches and distinguish vegetarian from non-vegetarian services.

Apply `202612160030_kyc_upload_cleanup.sql` before deploying `partner-kyc-upload`. Interrupted uploads are queued for cleanup after one hour; keep the scheduled `partner-kyc-cleanup` worker running.

Apply `202612160023_partner_price_integrity.sql` after the payout migration. Partner job completion requires a positive price; changes to booked prices, workers, or completion state require a separate financial reconciliation procedure. Review customer-side update paths in staging before applying this guard.

Migration `202612160022_partner_cashfree_payouts.sql` adds durable transfer reservations and blocks manual settlement of a production transfer. Deploy `partner-admin-review` and `partner-cashfree-webhook` (the latter with `--no-verify-jwt`) after applying the migration. The webhook verifies the raw-body signature and fetches the transfer from Cashfree before updating the ledger. Admins can initiate or reconcile from the settlement dialog.

Configure server-side Edge secrets `CASHFREE_PAYOUT_CLIENT_ID`, `CASHFREE_PAYOUT_CLIENT_SECRET`, `CASHFREE_ENVIRONMENT=sandbox`, and `CASHFREE_PAYOUT_ENABLED=true`. Register the webhook URL `https://<project-ref>.supabase.co/functions/v1/partner-cashfree-webhook` with Cashfree. Never put these secrets in Android. Production additionally requires `CASHFREE_PRODUCTION_CONFIRMED=true` and `CASHFREE_ENVIRONMENT=production`; enable only after merchant activation, beneficiary verification, sandbox testing and finance approval. See [Cashfree payout API](https://docs.cashfree.com/reference/payouts-version2-apis) and [SDK](https://github.com/cashfree/cashfree-payout-sdk-nodejs).

Sandbox transfers do not mark real earnings paid. A production success records settlement only after checking transfer ID, amount, UPI destination and mode. Timeouts must be reconciled with the existing ID. Failed or reversed transfers require finance review; do not create a replacement payment blindly. Reversed transfers appear in the admin queue, but the original settlement remains in the ledger and must be reconciled by finance. Monitor `partner_cashfree_exceptions()` from a trusted server and reconcile unresolved transfers regularly. Provider activation and real sandbox/production verification remain outstanding.

Deploy `partner-cashfree-reconcile` with `--no-verify-jwt` and set a random server-only `CASHFREE_RECONCILE_SECRET`. Schedule POST requests with `x-reconcile-secret` from a trusted scheduler. The function checks up to 20 transfers per run, including recent successes for reversals. Monitor failed checks and manually reconcile older reversals and failed transfers. Never expose the scheduler secret to the app.

Super admins must independently verify the beneficiary and UPI destination before marking it verified. Changing the destination invalidates verification. Closure purge removes verification records; financial transfer records retain the destination for reconciliation. Establish a legally reviewed retention and access policy before launch.

Cashgram is an alternative to collecting payout details directly. Confirm merchant eligibility, activation/KYC, fees, settlement timing, and applicable terms with [Cashfree](https://www.cashfree.com/payouts/). Cashgram is not implemented here.

RazorpayX Payouts is an alternative if the business already qualifies and completes RazorpayX activation. It supports UPI and bank transfer modes and payout status webhooks, but requires RazorpayX account activation and KYC. See [RazorpayX Payouts](https://razorpay.com/x/payouts/) and [RazorpayX payout activation documentation](https://github.com/razorpay/markdown-docs/blob/master/x/payouts.md).
