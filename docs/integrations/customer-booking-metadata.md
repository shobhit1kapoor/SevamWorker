# Customer booking metadata

The partner matcher needs the selected catalog service and structured city/area.
The existing customer create-job action writes only a broad type and free text.
Copy `customer-booking-metadata.ts` and
`supabase/functions/_shared/partner_catalog.ts` into
`sevam-web/lib/server/jobs/` (rename the latter to `partner_catalog.ts`).
Change the helper import to `./partner_catalog` in the customer repository.
Extend the customer booking UI and Zod schema to collect the selected category,
service and structured locality. In the authenticated create-job action, call
`partnerBookingMetadata(parsed.data)` and reject null. Spread its result into
the Prisma job create data after adding nullable `serviceName`, `city` and
`area` fields to the Prisma model and regenerating the client. Derive the
customer ID from the verified session as before, never from request input.

Migration `202612160045_customer_job_types.sql` adds COOKING, LABOUR, GROOMING
and PEST_CONTROL to the shared database enum. Apply it before adding these
same values to the customer Prisma enum and regenerating its client. Enable
the corresponding customer UI options only after both deployments are verified.
The helper maps all ten partner categories to these or existing enum values.
Do not silently map them to OTHER: the partner matcher uses the type as well as
the exact service and locality. The database rejects partially supplied metadata;
legacy jobs without it remain ineligible for partner matching.

The combined, type-checked customer integration is in
`sevam-web-customer-integration.patch`. It includes the OTP patch; apply only
the combined patch to a clean customer checkout, not both patches. Run
`git apply --check path/to/sevam-web-customer-integration.patch` first, then
apply it, run `npm run prisma:generate` and `npx tsc --noEmit`. Apply the
partner database migrations before deploying the customer app. New category
prices are deliberately zero and booking is blocked until the business
approves and configures rates in `lib/utils/pricing.ts`. Configure the bridge
secret as described in the customer OTP guide. The patch has not been deployed.
CI checks the patch against customer revision
`fa3dd930beb7aa8d33a6ff2dcfb8914d84ba5fbf`. Recheck against the current
customer branch before applying it there.
The patch includes `node --test scripts/test-partner-booking.cjs`, which checks
every catalog service and rejects mismatched services and invalid localities.
