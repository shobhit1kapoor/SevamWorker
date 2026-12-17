create table if not exists public.partner_settlements (
  id uuid primary key default gen_random_uuid(),
  "jobId" text not null unique references public.partner_job_earnings("jobId"),
  "workerId" text not null references public.worker_profiles(id),
  amount numeric not null check (amount >= 0),
  provider text not null check (length(trim(provider)) between 1 and 80),
  reference text not null check (length(trim(reference)) between 1 and 200),
  "recordedAt" timestamptz not null default now(),
  unique (provider, reference)
);
alter table public.partner_settlements enable row level security;
revoke all on public.partner_settlements from public, anon, authenticated;
grant select on public.partner_settlements to service_role;

-- Call only after verifying a successful transfer with the payment provider.
create or replace function public.partner_record_settlement(p_job_id text, p_provider text, p_reference text, p_amount numeric)
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_earning public.partner_job_earnings%rowtype;
  v_existing public.partner_settlements%rowtype;
  v_id uuid;
begin
  select * into v_earning from public.partner_job_earnings where "jobId" = p_job_id for update;
  if not found or v_earning."completedAt" is null or v_earning."workerAmount" is null then
    raise exception 'Completed earning not found';
  end if;
  if p_amount is distinct from v_earning."workerAmount" or coalesce(length(trim(p_provider)), 0) not between 1 and 80
    or coalesce(length(trim(p_reference)), 0) not between 1 and 200 then
    raise exception 'Invalid settlement details';
  end if;
  select * into v_existing from public.partner_settlements where "jobId" = p_job_id;
  if found then
    if v_existing.provider = trim(p_provider) and v_existing.reference = trim(p_reference) and v_existing.amount = p_amount then
      return v_existing.id;
    end if;
    raise exception 'Job already settled';
  end if;
  insert into public.partner_settlements ("jobId", "workerId", amount, provider, reference)
  values (p_job_id, v_earning."workerId", p_amount, trim(p_provider), trim(p_reference)) returning id into v_id;
  return v_id;
end;
$$;
revoke all on function public.partner_record_settlement(text, text, text, numeric) from public, anon, authenticated;
grant execute on function public.partner_record_settlement(text, text, text, numeric) to service_role;
