# Staging launch audit

Checked on 2026-12-16 against the dedicated staging project. These are
read-only readiness checks, not evidence of a successful real payment or SMS.
Production was not changed.

## Verified

- Schema version `202612160063`, required objects, private KYC bucket, assignment
  and suspension guards, category coverage and booking metadata checks passed.
- Phone login is enabled, uses six-digit OTPs, has no test OTP or auto-confirm,
  and is set to Twilio. Twilio credentials are not configured in Auth.
- Authenticated partner endpoints rejected anonymous requests. The Cashfree
  webhook returned 503 because it is not configured, so its rejection gate did
  not pass.

## Launch blockers

1. Rotate the credentials previously shared in chat. Configure fresh Twilio
   credentials in Supabase Auth and confirm India DLT requirements before
   testing real OTP delivery. Never put these credentials in the Android app.
2. Provision a named super admin after sign-in. Obtain finance approval for
   service rates and the worker/platform split, then configure both in the
   admin interface. The staging readiness report currently fails all three.
3. Configure the customer SMS bridge, Firebase push delivery and bank encryption
   secrets. Verify real SMS and push delivery on staging devices.
4. Activate Cashfree, verify beneficiaries and test sandbox transfers and
   reconciliation. Production disbursement requires separate finance approval
   and explicit production configuration.
5. Verify the customer integration, full worker lifecycle and support isolation
   on staging. Complete security, data retention and artwork rights reviews.
6. Configure protected release signing and build the signed store bundle only
   after the above gates pass. Review production schema drift and backups before
   applying any production migration.

See [SETUP.md](../SETUP.md) for configuration and deployment instructions.
Re-run the hosted-backend, database, auth-configuration and provider-readiness
scripts with staging credentials supplied through the process environment.
Do not treat passing CI or synthetic sessions as proof of live provider delivery.
