create extension if not exists pgcrypto;

-- Sevam Partner additive backend schema.
-- Safe to run after the existing customer schema: it preserves current tables and
-- adds worker-specific fields/tables needed by the partner app.

do $$
begin
  if exists (select 1 from pg_type where typname = 'UserType') then
    alter type "UserType" add value if not exists 'WORKER';
  end if;
end $$;

alter table public.worker_profiles
  add column if not exists "onboardingStep" text not null default 'BASIC_PROFILE',
  add column if not exists "kycStatus" text not null default 'NOT_STARTED',
  add column if not exists "approvalStatus" text not null default 'NOT_SUBMITTED',
  add column if not exists "primaryCategory" text,
  add column if not exists city text,
  add column if not exists area text,
  add column if not exists "serviceRadiusKm" numeric not null default 8,
  add column if not exists availability text,
  add column if not exists "payoutStatus" text not null default 'NOT_ADDED',
  add column if not exists "profileCompletedAt" timestamp without time zone,
  add column if not exists "submittedForReviewAt" timestamp without time zone,
  add column if not exists "approvedAt" timestamp without time zone,
  add column if not exists "rejectedAt" timestamp without time zone,
  add column if not exists "rejectionReason" text;

alter table public.jobs
  add column if not exists "startOtpCode" text,
  add column if not exists "completionOtpCode" text;

alter table public.booking_assignments
  add column if not exists "workerStatus" text not null default 'REQUESTED',
  add column if not exists "onTheWayAt" timestamp without time zone,
  add column if not exists "arrivedAt" timestamp without time zone;

do $$
begin
  -- A previous failed copy of this migration may have created these new tables
  -- with lowercase camelCase columns. They are partner-only additive tables, so
  -- recreate them when that broken shape is detected.
  if exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_services' and column_name = 'workerid'
  ) and not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_services' and column_name = 'workerId'
  ) then
    drop table public.worker_services cascade;
  end if;

  if exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_payout_accounts' and column_name = 'workerid'
  ) and not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_payout_accounts' and column_name = 'workerId'
  ) then
    drop table public.worker_payout_accounts cascade;
  end if;

  if exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_kyc_documents' and column_name = 'workerid'
  ) and not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_kyc_documents' and column_name = 'workerId'
  ) then
    drop table public.worker_kyc_documents cascade;
  end if;

  if exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_job_rejections' and column_name = 'workerid'
  ) and not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'worker_job_rejections' and column_name = 'workerId'
  ) then
    drop table public.worker_job_rejections cascade;
  end if;
end $$;

create table if not exists public.worker_services (
  id text primary key default gen_random_uuid()::text,
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  "categoryId" text references public.service_categories(id),
  "serviceId" text references public.services(id),
  "categoryName" text not null,
  "serviceName" text,
  "skillName" text,
  "isActive" boolean not null default true,
  "createdAt" timestamp without time zone not null default current_timestamp,
  "updatedAt" timestamp without time zone not null default current_timestamp
);

create table if not exists public.worker_payout_accounts (
  id text primary key default gen_random_uuid()::text,
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  type text not null default 'UPI',
  "upiId" text,
  "bankName" text,
  "accountHolderName" text,
  "accountLast4" text,
  ifsc text,
  "isVerified" boolean not null default false,
  "createdAt" timestamp without time zone not null default current_timestamp,
  "updatedAt" timestamp without time zone not null default current_timestamp
);

create table if not exists public.worker_kyc_documents (
  id text primary key default gen_random_uuid()::text,
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  "idType" text not null default 'Aadhaar',
  "governmentIdUrl" text,
  "selfieUrl" text,
  "addressProofUrl" text,
  status text not null default 'NOT_STARTED',
  "rejectionReason" text,
  "submittedAt" timestamp without time zone,
  "reviewedAt" timestamp without time zone,
  "createdAt" timestamp without time zone not null default current_timestamp,
  "updatedAt" timestamp without time zone not null default current_timestamp
);

create table if not exists public.worker_job_rejections (
  id text primary key default gen_random_uuid()::text,
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  "jobId" text not null references public.jobs(id) on delete cascade,
  reason text,
  "createdAt" timestamp without time zone not null default current_timestamp,
  unique ("workerId", "jobId")
);

create index if not exists worker_profiles_user_id_idx on public.worker_profiles("userId");
create index if not exists worker_profiles_approval_idx on public.worker_profiles("approvalStatus", "isApproved", "isOnline");
create index if not exists worker_services_worker_idx on public.worker_services("workerId", "isActive");
create index if not exists worker_services_service_idx on public.worker_services("serviceId", "categoryId");
create index if not exists worker_payout_worker_idx on public.worker_payout_accounts("workerId");
create index if not exists worker_kyc_worker_idx on public.worker_kyc_documents("workerId");
create index if not exists worker_job_rejections_worker_idx on public.worker_job_rejections("workerId");
create index if not exists booking_assignments_worker_status_idx on public.booking_assignments("workerId", "workerStatus");

create unique index if not exists worker_payout_one_active_idx on public.worker_payout_accounts("workerId");
create unique index if not exists worker_kyc_one_active_idx on public.worker_kyc_documents("workerId");
create unique index if not exists booking_assignments_job_worker_idx on public.booking_assignments("jobId", "workerId");

alter table public.worker_services enable row level security;
alter table public.worker_payout_accounts enable row level security;
alter table public.worker_kyc_documents enable row level security;
alter table public.worker_job_rejections enable row level security;

drop policy if exists "Workers can read their services" on public.worker_services;
create policy "Workers can read their services"
on public.worker_services for select
to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);

drop policy if exists "Workers can read their payout accounts" on public.worker_payout_accounts;
create policy "Workers can read their payout accounts"
on public.worker_payout_accounts for select
to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);

drop policy if exists "Workers can read their KYC documents" on public.worker_kyc_documents;
create policy "Workers can read their KYC documents"
on public.worker_kyc_documents for select
to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);

drop policy if exists "Workers can read their job rejections" on public.worker_job_rejections;
create policy "Workers can read their job rejections"
on public.worker_job_rejections for select
to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);
