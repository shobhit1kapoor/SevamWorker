create table if not exists public.partner_admins (
  "userId" uuid primary key references auth.users(id) on delete cascade,
  role text not null default 'REVIEWER' check (role in ('REVIEWER', 'SUPER_ADMIN')),
  "createdAt" timestamp without time zone not null default (now() at time zone 'utc')
);

create table if not exists public.partner_admin_reviews (
  id text primary key default gen_random_uuid()::text,
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  "reviewedBy" uuid not null references auth.users(id),
  decision text not null check (decision in ('APPROVED', 'REJECTED')),
  reason text,
  "createdAt" timestamp without time zone not null default (now() at time zone 'utc')
);

create index if not exists partner_admin_reviews_worker_idx on public.partner_admin_reviews("workerId", "createdAt" desc);
alter table public.partner_admins enable row level security;
alter table public.partner_admin_reviews enable row level security;
revoke all on public.partner_admins, public.partner_admin_reviews from public, anon, authenticated;
grant all on public.partner_admins, public.partner_admin_reviews to service_role;

create or replace function public.partner_admin_review_worker(
  p_admin_user_id uuid,
  p_worker_id text,
  p_decision text,
  p_reason text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_worker public.worker_profiles%rowtype;
  v_documents public.worker_kyc_documents%rowtype;
  v_payout public.worker_payout_accounts%rowtype;
  v_decision text := upper(coalesce(p_decision, ''));
  v_reason text := nullif(left(trim(coalesce(p_reason, '')), 1000), '');
  v_now timestamp without time zone := now() at time zone 'utc';
  v_service_count integer;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin_user_id) then
    raise exception using message = 'Admin access required';
  end if;
  if v_decision not in ('APPROVED', 'REJECTED') then
    raise exception using message = 'Invalid review decision';
  end if;
  if v_decision = 'REJECTED' and v_reason is null then
    raise exception using message = 'A rejection reason is required';
  end if;

  select * into v_worker from public.worker_profiles where id = p_worker_id for update;
  if not found then raise exception using message = 'Worker not found'; end if;
  if v_worker."approvalStatus" <> 'UNDER_REVIEW' then
    raise exception using message = 'Worker is not awaiting review';
  end if;

  if v_decision = 'APPROVED' then
    select * into v_documents from public.worker_kyc_documents where "workerId" = p_worker_id;
    select * into v_payout from public.worker_payout_accounts where "workerId" = p_worker_id;
    select count(*) into v_service_count from public.worker_services
      where "workerId" = p_worker_id and "isActive" is true;
    if v_documents."governmentIdUrl" is null or v_documents."selfieUrl" is null
      or v_documents."addressProofUrl" is null or v_service_count = 0
      or coalesce(v_payout."upiId", '') !~ '^[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}$'
      or coalesce(v_worker."primaryCategory", '') not in (
        'Electrician', 'Plumber', 'House Help', 'House Cooking', 'Haircut/Grooming',
        'Labour', 'Carpentry', 'Miscellaneous', 'Appliance Repair', 'Pest Control'
      ) or coalesce(v_worker.city, '') = ''
      or coalesce(v_worker.area, '') = '' then
      raise exception using message = 'Worker onboarding is incomplete';
    end if;

    update public.worker_profiles
    set "approvalStatus" = 'APPROVED', "isApproved" = true, "isOnline" = false,
        "onboardingStep" = 'APPROVED', "kycStatus" = 'VERIFIED',
        "approvedAt" = v_now, "rejectedAt" = null, "rejectionReason" = null, "updatedAt" = v_now
    where id = p_worker_id;
    update public.worker_kyc_documents
    set status = 'VERIFIED', "rejectionReason" = null, "reviewedAt" = v_now, "updatedAt" = v_now
    where "workerId" = p_worker_id;
  else
    update public.worker_profiles
    set "approvalStatus" = 'REJECTED', "isApproved" = false, "isOnline" = false,
        "onboardingStep" = 'KYC', "kycStatus" = 'REJECTED', "rejectedAt" = v_now,
        "rejectionReason" = v_reason, "updatedAt" = v_now
    where id = p_worker_id;
    update public.worker_kyc_documents
    set status = 'REJECTED', "rejectionReason" = v_reason, "reviewedAt" = v_now, "updatedAt" = v_now
    where "workerId" = p_worker_id;
  end if;

  insert into public.partner_admin_reviews ("workerId", "reviewedBy", decision, reason, "createdAt")
  values (p_worker_id, p_admin_user_id, v_decision, v_reason, v_now);
  return jsonb_build_object('workerId', p_worker_id, 'decision', v_decision, 'reviewedAt', v_now);
end;
$$;

revoke all on function public.partner_admin_review_worker(uuid, text, text, text) from public, anon, authenticated;
grant execute on function public.partner_admin_review_worker(uuid, text, text, text) to service_role;
