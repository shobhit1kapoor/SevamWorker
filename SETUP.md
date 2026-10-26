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

## Commands

```powershell
.\gradlew.bat :app:compileDebugKotlin
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:installDebug
```

## Development Login

Use the debug shortcuts while worker backend auth is not connected or while Twilio SMS is not configured.

## Supabase Backend

Run `supabase/migrations/202606080001_partner_backend.sql` in the Supabase SQL editor or via the Supabase CLI. Deploy these functions after setting Supabase function secrets for `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY`:

```powershell
supabase functions deploy partner-profile
supabase functions deploy partner-jobs
supabase functions deploy partner-job-action
supabase functions deploy partner-earnings
supabase functions deploy partner-support
```

Configure Supabase Auth phone login with Twilio in the Supabase dashboard before testing real OTP.
