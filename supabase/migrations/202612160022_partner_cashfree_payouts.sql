create table public.partner_payout_transfers (
  "jobId" text not null references public.partner_job_earnings("jobId"),
  "transferId" text not null unique check (length("transferId") <= 40),
  "workerId" text not null references public.worker_profiles(id),
  amount numeric not null check (amount >= 1),
  vpa text not null,
  environment text not null check (environment in ('sandbox', 'production')),
  status text not null default 'RESERVED' check (status in ('RESERVED', 'PENDING', 'SUCCESS', 'FAILED', 'REVERSED')),
  "requestedBy" uuid not null references auth.users(id),
  "createdAt" timestamptz not null default now(),
  "updatedAt" timestamptz not null default now(),
  "lastCheckedAt" timestamptz,
  primary key ("jobId", environment)
);
alter table public.partner_payout_transfers enable row level security;
revoke all on public.partner_payout_transfers from public, anon, authenticated;
grant select on public.partner_payout_transfers to service_role;
create table public.partner_payout_verifications (
  id uuid primary key default gen_random_uuid(),
  "workerId" text not null references public.worker_profiles(id),
  vpa text not null,
  "verifiedBy" uuid not null references auth.users(id),
  "verifiedAt" timestamptz not null default now()
);
alter table public.partner_payout_verifications enable row level security;
revoke all on public.partner_payout_verifications from public, anon, authenticated;

create function public.partner_reset_payout_verification()
returns trigger language plpgsql set search_path = public, pg_temp as $$
begin
  if new."upiId" is distinct from old."upiId" or new.type is distinct from old.type then new."isVerified" := false; end if;
  return new;
end;
$$;
create trigger partner_reset_payout_verification before update on public.worker_payout_accounts
for each row execute function public.partner_reset_payout_verification();
revoke all on function public.partner_reset_payout_verification() from public, anon, authenticated;

create function public.partner_verify_payout(p_admin uuid, p_worker text, p_vpa text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  update public.worker_payout_accounts set "isVerified" = true where "workerId" = p_worker and type = 'UPI' and "upiId" = p_vpa;
  if not found then raise exception 'Payout destination changed'; end if;
  insert into public.partner_payout_verifications ("workerId", vpa, "verifiedBy") values (p_worker, p_vpa, p_admin);
end;
$$;

-- Serialize reservations and manual settlements using the same earning row lock.
create function public.partner_reserve_cashfree(p_admin uuid, p_job text, p_environment text, p_create boolean)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare e public.partner_job_earnings%rowtype; t public.partner_payout_transfers%rowtype; v_vpa text;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  if p_environment not in ('sandbox', 'production') then raise exception 'Invalid environment'; end if;
  select * into e from public.partner_job_earnings where "jobId" = p_job for update;
  if not found or e."completedAt" is null or coalesce(e."workerAmount", 0) < 1 then raise exception 'Earning unavailable'; end if;
  select * into t from public.partner_payout_transfers where "jobId" = p_job and environment = p_environment;
  if found then
    if t.environment <> p_environment then raise exception 'Environment mismatch'; end if;
    return to_jsonb(t) || '{"created":false}'::jsonb;
  end if;
  if not p_create then raise exception 'Transfer not found'; end if;
  if exists (select 1 from public.partner_settlements where "jobId" = p_job) then raise exception 'Already settled'; end if;
  select "upiId" into v_vpa from public.worker_payout_accounts where "workerId" = e."workerId"
    and type = 'UPI' and "isVerified" = true order by "updatedAt" desc limit 1 for update;
  if coalesce(v_vpa, '') !~ '^[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}$' then raise exception 'UPI unavailable'; end if;
  insert into public.partner_payout_transfers ("jobId", "transferId", "workerId", amount, vpa, environment, "requestedBy")
  values (p_job, 'sf' || replace(gen_random_uuid()::text, '-', ''), e."workerId", e."workerAmount", v_vpa, p_environment, p_admin)
  returning * into t;
  return to_jsonb(t) || '{"created":true}'::jsonb;
end;
$$;

-- Prevent a manual settlement racing a reserved or already paid provider transfer.
alter function public.partner_record_settlement(text, text, text, numeric) rename to partner_record_settlement_internal;
revoke all on function public.partner_record_settlement_internal(text, text, text, numeric) from public, anon, authenticated, service_role;
create function public.partner_record_settlement(p_job_id text, p_provider text, p_reference text, p_amount numeric)
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
begin
  perform 1 from public.partner_job_earnings where "jobId" = p_job_id for update;
  if exists (select 1 from public.partner_payout_transfers where "jobId" = p_job_id and environment = 'production') then
    raise exception 'Provider transfer exists; reconcile through provider';
  end if;
  return public.partner_record_settlement_internal(p_job_id, p_provider, p_reference, p_amount);
end;
$$;

-- A reversed transfer stays locked against repayment and is surfaced for finance review.
create function public.partner_cashfree_exceptions()
returns table ("jobId" text, "transferId" text, status text, environment text)
language sql security definer set search_path = public, pg_temp as $$
  select t."jobId", t."transferId", t.status, t.environment from public.partner_payout_transfers t
  where t.status in ('RESERVED', 'PENDING', 'FAILED', 'REVERSED') order by t."updatedAt";
$$;
revoke all on function public.partner_cashfree_exceptions() from public, anon, authenticated;
grant execute on function public.partner_cashfree_exceptions() to service_role;

create function public.partner_cashfree_reconcile_batch(p_environment text)
returns table ("transferId" text, amount numeric, vpa text)
language sql security definer set search_path = public, pg_temp as $$
  select t."transferId", t.amount, t.vpa from public.partner_payout_transfers t
  where t.environment = p_environment and (t.status in ('RESERVED', 'PENDING') or
    (t.status = 'SUCCESS' and t."updatedAt" > now() - interval '30 days'))
  order by t."lastCheckedAt" nulls first, t."createdAt" limit 20;
$$;
create function public.partner_cashfree_checked(p_transfer text)
returns void language sql security definer set search_path = public, pg_temp as $$
  update public.partner_payout_transfers set "lastCheckedAt" = now() where "transferId" = p_transfer;
$$;
revoke all on function public.partner_cashfree_reconcile_batch(text), public.partner_cashfree_checked(text) from public, anon, authenticated;
grant execute on function public.partner_cashfree_reconcile_batch(text), public.partner_cashfree_checked(text) to service_role;

-- Include reversed transfers in the admin reconciliation queue even if previously settled.
create or replace function public.partner_pending_settlements()
returns table ("jobId" text, "workerId" text, "workerAmount" numeric, "completedAt" timestamptz)
language sql security definer set search_path = public, pg_temp as $$
  select e."jobId", e."workerId", e."workerAmount", e."completedAt"
  from public.partner_job_earnings e
  where e."completedAt" is not null and (not exists (
    select 1 from public.partner_settlements s where s."jobId" = e."jobId"
  ) or exists (select 1 from public.partner_payout_transfers t where t."jobId" = e."jobId"
    and t.environment = 'production' and t.status = 'REVERSED'))
  order by e."completedAt" desc, e."jobId" limit 100;
$$;
-- Resolve the renamed function explicitly for provider success.
create or replace function public.partner_apply_cashfree_status(p_transfer text, p_status text, p_amount numeric, p_vpa text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare t public.partner_payout_transfers%rowtype;
begin
  select * into t from public.partner_payout_transfers where "transferId" = p_transfer for update;
  if not found or t.amount is distinct from p_amount or lower(t.vpa) is distinct from lower(p_vpa) then raise exception 'Transfer mismatch'; end if;
  if p_status not in ('PENDING', 'SUCCESS', 'FAILED', 'REVERSED') then raise exception 'Invalid status'; end if;
  if t.status = p_status then return; end if;
  if t.status in ('FAILED', 'REVERSED') or (t.status = 'SUCCESS' and p_status <> 'REVERSED') then raise exception 'Invalid transfer transition'; end if;
  if p_status = 'SUCCESS' and t.environment = 'production' then
    perform public.partner_record_settlement_internal(t."jobId", 'Cashfree ' || t.environment, t."transferId", t.amount);
  end if;
  update public.partner_payout_transfers set status = p_status, "updatedAt" = now() where "transferId" = t."transferId";
end;
$$;

-- Do not erase the destination while a provider outcome is unresolved.
do $migration$
declare definition text; anchor text := '  delete from public.worker_kyc_documents';
begin
  select pg_get_functiondef('public.partner_purge_closed_worker(uuid,text,boolean)'::regprocedure) into definition;
  if position(anchor in definition) = 0 then raise exception 'Purge guard anchor missing'; end if;
  execute replace(definition, anchor, '  if exists (select 1 from public.partner_payout_transfers where "workerId" = p_worker and (status in (''RESERVED'', ''PENDING'', ''REVERSED'') or (environment = ''production'' and status = ''FAILED''))) then
    raise exception ''Unresolved provider transfer remains'';
  end if;
  delete from public.partner_payout_verifications where "workerId" = p_worker;
' || anchor);
end;
$migration$;
revoke all on function public.partner_reserve_cashfree(uuid,text,text,boolean), public.partner_apply_cashfree_status(text,text,numeric,text),
  public.partner_record_settlement(text,text,text,numeric) from public, anon, authenticated;
grant execute on function public.partner_reserve_cashfree(uuid,text,text,boolean), public.partner_apply_cashfree_status(text,text,numeric,text),
  public.partner_record_settlement(text,text,text,numeric) to service_role;
revoke all on function public.partner_verify_payout(uuid,text,text) from public, anon, authenticated;
grant execute on function public.partner_verify_payout(uuid,text,text) to service_role;
