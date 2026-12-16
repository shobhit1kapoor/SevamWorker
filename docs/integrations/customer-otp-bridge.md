# Customer job OTP bridge

The existing customer web app uses its own signed session and Prisma IDs. It cannot
call the Supabase-user branch of `customer-job-otp` with that session. Use the
server-only bridge in `customer-job-otp-action.ts` instead. Copy the action into
the customer repository at the path in its first comment, then call it from the
authenticated customer job detail screen for START or COMPLETION. Never send
the bridge secret to the browser or accept a customer ID from the browser.

For the referenced customer repository revision, a tested patch is included as
`sevam-web-customer-otp.patch`. In the customer checkout, run
`git apply --check path/to/sevam-web-customer-otp.patch`, then
`git apply path/to/sevam-web-customer-otp.patch` and `npm run prisma:generate`.
It adds the tracking-screen action and exposes the existing database
`workerStatus` through Prisma. TypeScript passed against the cloned repository;
live SMS delivery was not tested. Apply the Supabase migrations first.
Review the patch if the customer branch has changed.

1. Generate a dedicated random secret of at least 32 characters. Configure
   `CUSTOMER_OTP_BRIDGE_SECRET` in both the customer server and Supabase Edge
   secrets. Set `SUPABASE_URL` on the customer server to the HTTPS project URL.
2. Deploy `customer-job-otp` with JWT gateway verification disabled as configured
   in `supabase/config.toml`. The function itself validates the HMAC or a
   Supabase user token. Configure the Twilio Edge secrets and apply all migrations.
3. The customer server must authenticate the session and enforce account bans.
   The Edge Function independently checks the account and reads its phone from
   the database. Only the job owner can issue codes; job state, cooldown and
   daily limits are enforced by the database. Codes are never returned to the
   server or browser.
4. Verify with two staging customers: the owner receives the SMS only in the
   correct job state; another customer, a banned account, expired signatures
   and altered payloads are rejected. Verify worker start/completion using the
   received code. Monitor SMS delivery and rate limits.

The signed bytes are UTF-8 `customer-job-otp\n<unix-seconds>\n<raw JSON body>`.
Send lowercase hex HMAC-SHA256 in `x-sevam-signature` and the timestamp in
`x-sevam-timestamp`. Signatures expire after 60 seconds. Use TLS and synchronized
server clocks. Replay within that window is constrained by the database cooldown.
This bridge authorizes OTP issuance only; it does not link customer and worker
Supabase identities or authorize any other customer API.
