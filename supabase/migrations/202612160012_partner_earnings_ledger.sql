create table if not exists public.partner_earning_policy (
  singleton boolean primary key default true check (singleton),
  worker_basis_points integer not null check (worker_basis_points between 0 and 10000),
  updated_at timestamptz not null default now()
);
create table if not exists public.partner_job_earnings (
  "jobId" text primary key references public.jobs(id),
  "workerId" text not null references public.worker_profiles(id),
  "basisPoints" integer not null check ("basisPoints" between 0 and 10000),
  "agreedAt" timestamptz not null default now(),
  "grossAmount" numeric,
  "workerAmount" numeric,
  "completedAt" timestamptz
);
alter table public.partner_earning_policy enable row level security;
alter table public.partner_job_earnings enable row level security;
revoke all on public.partner_earning_policy, public.partner_job_earnings from public, anon, authenticated;
grant all on public.partner_earning_policy, public.partner_job_earnings to service_role;
create index if not exists partner_job_earnings_worker_idx on public.partner_job_earnings ("workerId", "completedAt" desc);

create or replace function public.partner_record_job_earnings()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_rate integer;
  v_gross numeric;
begin
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null then
    select worker_basis_points into v_rate from public.partner_earning_policy where singleton;
    if v_rate is null then raise exception using message = 'Partner earnings policy is not configured'; end if;
    insert into public.partner_job_earnings ("jobId", "workerId", "basisPoints")
    values (new.id, new."workerId", v_rate);
  elsif new.status::text = 'COMPLETED' and old.status::text <> 'COMPLETED' and new."workerId" is not null then
    select "basisPoints" into v_rate from public.partner_job_earnings
    where "jobId" = new.id and "workerId" = new."workerId" for update;
    if v_rate is null then raise exception using message = 'Partner earnings agreement is missing'; end if;
    v_gross := coalesce(new."finalPrice", new."estimatedPrice");
    if v_gross is null or v_gross < 0 then raise exception using message = 'Invalid job price'; end if;
    update public.partner_job_earnings set "grossAmount" = v_gross,
      "workerAmount" = round(v_gross * v_rate / 10000), "completedAt" = now()
    where "jobId" = new.id;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_record_job_earnings() from public, anon, authenticated;
drop trigger if exists partner_record_job_earnings on public.jobs;
create trigger partner_record_job_earnings after update of status, "workerId" on public.jobs
for each row execute function public.partner_record_job_earnings();

create or replace function public.partner_worker_earnings(p_worker_id text)
returns jsonb language sql security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
    'totalEarnings', coalesce(sum("workerAmount"), 0),
    'todayEarnings', coalesce(sum("workerAmount") filter (where "completedAt" >= date_trunc('day', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata'), 0),
    'weeklyEarnings', coalesce(sum("workerAmount") filter (where "completedAt" >= date_trunc('week', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata'), 0),
    'todayJobs', (select count(*) from public.jobs where "workerId" = p_worker_id and status::text <> 'CANCELLED'
      and "scheduledAt" >= (date_trunc('day', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata') at time zone 'UTC'
      and "scheduledAt" < ((date_trunc('day', now() at time zone 'Asia/Kolkata') + interval '1 day') at time zone 'Asia/Kolkata') at time zone 'UTC')
  ) from public.partner_job_earnings where "workerId" = p_worker_id and "completedAt" is not null;
$$;
revoke all on function public.partner_worker_earnings(text) from public, anon, authenticated;
grant execute on function public.partner_worker_earnings(text) to service_role;

-- The legacy transition also updates a cached earnings total using a fixed split.
-- Replace that cache with the ledger total within the same transaction.
alter function public.partner_worker_job_action(text, text, text, text) rename to partner_worker_job_action_legacy;
revoke all on function public.partner_worker_job_action_legacy(text, text, text, text) from public, anon, authenticated, service_role;
create function public.partner_worker_job_action(p_worker_id text, p_job_id text, p_action text, p_otp text default '')
returns jsonb language plpgsql security definer set search_path = public, extensions, pg_temp as $$
declare
  v_result jsonb;
  v_previous_total numeric;
begin
  select coalesce("totalEarnings", 0) into v_previous_total from public.worker_profiles where id = p_worker_id for update;
  v_result := public.partner_worker_job_action_legacy(p_worker_id, p_job_id, p_action, p_otp);
  if v_result->>'status' = 'COMPLETED' then
    update public.worker_profiles set "totalEarnings" = coalesce(v_previous_total, 0) + (
      select "workerAmount" from public.partner_job_earnings where "jobId" = p_job_id and "workerId" = p_worker_id
    ) where id = p_worker_id;
  end if;
  return v_result;
end;
$$;
revoke all on function public.partner_worker_job_action(text, text, text, text) from public, anon, authenticated;
grant execute on function public.partner_worker_job_action(text, text, text, text) to service_role;
