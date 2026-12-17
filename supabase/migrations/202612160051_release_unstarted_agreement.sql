-- Preserve the agreement when an unstarted job is cancelled or released.
create table public.partner_agreement_releases (
  id uuid primary key default gen_random_uuid(),
  "jobId" text not null references public.jobs(id),
  "workerId" text not null references public.worker_profiles(id),
  agreement jsonb not null,
  reason text not null check (reason in ('CANCELLED', 'REASSIGNED')),
  "releasedAt" timestamptz not null default now()
);
alter table public.partner_agreement_releases enable row level security;
revoke all on public.partner_agreement_releases from public, anon, authenticated;
grant select on public.partner_agreement_releases to service_role;

create or replace function public.partner_guard_booked_price()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare v_price numeric; agreement public.partner_job_earnings%rowtype; assignment jsonb;
begin
  select * into agreement from public.partner_job_earnings where "jobId" = old.id for update;
  if found and old.status::text = 'ACCEPTED' and agreement."completedAt" is null
    and ((new.status::text = 'PENDING' and new."workerId" is null)
      or (new.status::text = 'CANCELLED' and new."workerId" is not distinct from old."workerId"))
    and coalesce(new."finalPrice", new."estimatedPrice") is not distinct from coalesce(old."finalPrice", old."estimatedPrice") then
    select to_jsonb(a) into assignment from public.booking_assignments a
      where a."jobId" = old.id and a."workerId" = agreement."workerId";
    insert into public.partner_agreement_releases ("jobId","workerId",agreement,reason)
      values (old.id, agreement."workerId", to_jsonb(agreement) || jsonb_build_object('assignment', assignment),
        case when new.status::text = 'CANCELLED' then 'CANCELLED' else 'REASSIGNED' end);
    delete from public.partner_job_earnings where "jobId" = old.id;
    update public.booking_assignments set "workerStatus" = 'CANCELLED', "updatedAt" = now() at time zone 'UTC'
      where "jobId" = old.id and "workerId" = agreement."workerId";
    if new.status::text = 'PENDING' then
      delete from public.booking_assignments where "jobId" = old.id and "workerId" = agreement."workerId";
      insert into public.worker_job_rejections ("workerId","jobId",reason)
        values (agreement."workerId", old.id, 'Released after acceptance')
        on conflict ("workerId","jobId") do nothing;
    end if;
    insert into public.partner_inbox ("workerId","eventKey",title,body)
      values (agreement."workerId", 'release:' || gen_random_uuid()::text, 'Job cancelled',
        'This job is no longer assigned to you. Contact support for cancellation questions.');
  elsif found and (new."workerId" is distinct from old."workerId"
    or coalesce(new."finalPrice", new."estimatedPrice") is distinct from coalesce(old."finalPrice", old."estimatedPrice")
    or (old.status::text = 'COMPLETED' and new.status::text <> 'COMPLETED')) then
    raise exception 'Booked partner earnings require financial reconciliation';
  end if;
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null then
    v_price := coalesce(new."finalPrice", new."estimatedPrice");
    if v_price is null or v_price <= 0 or v_price::text in ('NaN', 'Infinity', '-Infinity')
      or v_price is distinct from coalesce(old."finalPrice", old."estimatedPrice") then
      raise exception 'A valid unchanged job price is required for acceptance';
    end if;
  end if;
  if new."workerId" is not null and new.status::text = 'COMPLETED' and old.status::text <> 'COMPLETED' then
    v_price := coalesce(new."finalPrice", new."estimatedPrice");
    if v_price is null or v_price <= 0 or v_price::text in ('NaN', 'Infinity', '-Infinity') then
      raise exception 'A positive job price is required before completion';
    end if;
  end if;
  return new;
end;
$$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160050' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160050', '202612160051');
end;
$migration$;
