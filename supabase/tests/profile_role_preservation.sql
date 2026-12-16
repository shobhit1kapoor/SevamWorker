\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create table public.users (id text primary key, name text, phone text, "userType" text, "updatedAt" timestamp);
create table public.worker_profiles (
  id text primary key, "userId" text, skills text[], "onboardingStep" text,
  "isOnline" boolean, "isApproved" boolean, "primaryCategory" text, city text, area text,
  availability text, "kycStatus" text, "approvalStatus" text, "payoutStatus" text,
  "notificationPreferences" jsonb, "submittedForReviewAt" timestamp,
  "profileCompletedAt" timestamp, "updatedAt" timestamp
);
create table public.worker_services ("workerId" text, "categoryName" text, "skillName" text, "serviceName" text, "updatedAt" timestamp);
create table public.worker_payout_accounts ("workerId" text unique, type text, "upiId" text, "updatedAt" timestamp);
\ir ../migrations/202612150012_atomic_partner_profile_save.sql
-- Simulate the function already installed by the older migration.
do $$
declare
  f regprocedure := 'public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text)'::regprocedure;
  definition text;
begin
  select pg_get_functiondef(f) into definition;
  execute replace(definition, 'phone = p_phone,', 'phone = p_phone, "userType" = ''WORKER'',');
end;
$$;
\ir ../migrations/202612160005_preserve_role_on_profile_save.sql
\ir ../migrations/202612160005_preserve_role_on_profile_save.sql
insert into public.users values ('u', 'Before', '123', 'CUSTOMER', now());
insert into public.worker_profiles (id, "userId", "isApproved") values ('w', 'u', false);
select public.partner_update_profile_atomic(
  'w', 'u', 'After', '123', array['PLUMBING'], 'BASIC_PROFILE', false, 'Plumber',
  'Delhi', 'North', '', '{}'::jsonb, 'NOT_STARTED', 'NOT_SUBMITTED', 'NOT_ADDED',
  '{}'::jsonb, null, now()::timestamp, false, 'Aadhaar', null, false, ''
);
do $$
begin
  if (select "userType" from public.users where id = 'u') <> 'CUSTOMER' then
    raise exception 'Profile save changed shared account role';
  end if;
  if (select name from public.users where id = 'u') <> 'After' then
    raise exception 'Profile save did not persist';
  end if;
  if has_function_privilege('authenticated', 'public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text)', 'EXECUTE') then
    raise exception 'Client can call privileged profile save';
  end if;
end;
$$;
rollback;
