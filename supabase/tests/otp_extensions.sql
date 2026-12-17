\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create schema extensions;
create extension pgcrypto with schema extensions;
create table public.worker_profiles (
  id text primary key, "isApproved" boolean, "approvalStatus" text,
  "isOnline" boolean, "totalJobs" integer, "totalEarnings" numeric, "updatedAt" timestamp
);
create table public.jobs (
  id text primary key, "customerId" text, "workerId" text, status text,
  "startOtpCode" text, "completionOtpCode" text, "estimatedPrice" numeric, "finalPrice" numeric,
  "acceptedAt" timestamp, "startedAt" timestamp, "completedAt" timestamp, "updatedAt" timestamp
);
create table public.booking_assignments (
  "jobId" text, "workerId" text, "workerStatus" text, "assignedAt" timestamp,
  "acceptedAt" timestamp, "onTheWayAt" timestamp, "arrivedAt" timestamp,
  "startedAt" timestamp, "completedAt" timestamp, "updatedAt" timestamp,
  unique ("jobId", "workerId")
);
\ir ../migrations/202612150005_secure_customer_job_otps.sql
\ir ../migrations/202612160006_otp_extension_search_path.sql
\ir ../migrations/202612160008_failed_otp_delivery.sql
insert into public.worker_profiles values ('w', true, 'APPROVED', true, 0, 0, now());
insert into public.jobs (id, "customerId", "workerId", status, "estimatedPrice") values ('j', 'c', 'w', 'ACCEPTED', 100);
insert into public.booking_assignments ("jobId", "workerId", "workerStatus") values ('j', 'w', 'ARRIVED');
select public.partner_issue_customer_job_otp('c', 'j', 'START', '123456');
select public.partner_failed_otp_delivery('j', 'START', '000000');
do $$
begin
  if not exists (select 1 from public.worker_job_otp_secrets where "jobId" = 'j' and "startOtpHash" is not null) then
    raise exception 'A stale delivery invalidated the current code';
  end if;
end;
$$;
select public.partner_failed_otp_delivery('j', 'START', '123456');
do $$
begin
  if not exists (select 1 from public.worker_job_otp_secrets where "jobId" = 'j' and "startOtpHash" is null
    and "startRequestedAt" is null and "startRequestCount" = 1) then
    raise exception 'Failed delivery cleanup or request count incorrect';
  end if;
end;
$$;
select public.partner_issue_customer_job_otp('c', 'j', 'START', '123456');
do $$
begin
  if public.partner_worker_job_action('w', 'j', 'START', '000000')->>'error' <> 'Invalid customer start OTP' then
    raise exception 'Wrong start code accepted';
  end if;
  if public.partner_worker_job_action('w', 'j', 'START', '123456')->>'status' <> 'STARTED' then
    raise exception 'Start failed';
  end if;
end;
$$;
select public.partner_issue_customer_job_otp('c', 'j', 'COMPLETION', '654321');
do $$
begin
  if public.partner_worker_job_action('w', 'j', 'COMPLETE', '654321')->>'status' <> 'COMPLETED' then
    raise exception 'Completion failed';
  end if;
  if exists (select 1 from public.worker_job_otp_secrets where "jobId" = 'j') then
    raise exception 'OTP secrets retained after completion';
  end if;
end;
$$;
rollback;
