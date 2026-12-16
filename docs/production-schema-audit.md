# Production schema audit

The Supabase dashboard for project `jvuhiqltwufzsjxhadga` was inspected using
read-only metadata queries. The project was restored from paused state. No
schema changes were applied during this inspection.

## Findings

- The dashboard labels the project as production, not staging.
- Public tables include `jobs`, `booking_assignments`, `users`, `worker_profiles`,
  `services` and `service_categories`. Partner columns including `kycStatus`,
  `approvalStatus` and `primaryCategory` already exist on `worker_profiles`.
- The inspected customer tables, including `customer_addresses`,
  `customer_profiles` and `customer_wallets`, had RLS disabled and no policies.
  Metadata also showed SELECT grants to `anon` and `authenticated` for those
  tables. This is a potential privacy exposure; no customer rows were read.
- A follow-up metadata query also found anonymous INSERT, UPDATE and DELETE
  privileges with RLS disabled on `users`, `worker_profiles`, `jobs`,
  `customer_addresses`, `customer_wallets` and `payments`. Treat this as urgent:
  effective writes also depend on constraints, triggers and API exposure.
  No writes were attempted to verify exploitability.
- `UserType` contains CUSTOMER, WORKER and ADMIN. `JobStatus` contains PENDING,
  ACCEPTED, IN_PROGRESS, COMPLETED, CANCELLED and DISPUTED. `JobType` contains
  PLUMBING, ELECTRICAL, PAINTING, CARPENTRY, CLEANING, AC_REPAIR,
  APPLIANCE_REPAIR and OTHER.
- No `supabase_migrations` tables appeared in the metadata query. Do not assume
  the repository migration history matches the hosted database.

## Rollout prerequisites

1. Have the database owner promptly assess the anonymous grants and exposure.
   Coordinate restrictions with the customer application owner; do not apply
   blanket policies to production without testing its access paths.
2. Create a separate staging project and restore a sanitized schema snapshot.
   Compare columns, constraints, functions, grants and migration history with
   the pinned customer schema and partner migrations. Resolve drift explicitly.
3. Run the migration chain and authenticated customer/worker isolation tests in
   staging. Validate customer booking, payment and support flows after RLS changes.
4. Back up production, review a migration preview and rollback plan, and obtain
   owner approval before applying any production changes.
