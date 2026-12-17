create table public.partner_worker_releases (
  id uuid primary key default gen_random_uuid(),
  "jobId" text not null references public.jobs(id),
  "workerId" text not null references public.worker_profiles(id),
  reason text not null check (reason in ('UNAVAILABLE','TRAVEL_ISSUE','SERVICE_MISMATCH','OTHER')),
  "createdAt" timestamptz not null default now()
);
alter table public.partner_worker_releases enable row level security;
revoke all on public.partner_worker_releases from public, anon, authenticated;
grant select on public.partner_worker_releases to service_role;

create function public.partner_release_job(p_worker text, p_job text, p_reason text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare j public.jobs%rowtype; a public.booking_assignments%rowtype;
begin
  if p_reason is null or p_reason not in ('UNAVAILABLE','TRAVEL_ISSUE','SERVICE_MISMATCH','OTHER') then
    raise exception 'Invalid release reason'; end if;
  perform 1 from public.users u join public.worker_profiles w on w."userId" = u.id
    where w.id = p_worker and u."bannedAt" is null for share of u;
  if not found then raise exception 'Worker account unavailable'; end if;
  perform 1 from public.worker_profiles where id = p_worker for update;
  select * into j from public.jobs where id = p_job for update;
  if not found then raise exception 'Job not found'; end if;
  if j."workerId" is distinct from p_worker then raise exception 'Job is not assigned to this worker'; end if;
  select * into a from public.booking_assignments where "jobId" = p_job and "workerId" = p_worker for update;
  if not found or j.status::text is distinct from 'ACCEPTED' or
    (a."workerStatus" in ('ACCEPTED','ON_THE_WAY','ARRIVED')) is not true then
    raise exception 'Invalid job transition'; end if;
  if not exists (select 1 from public.partner_job_earnings where "jobId" = p_job and "workerId" = p_worker and "completedAt" is null) then
    raise exception 'Partner earnings agreement is missing'; end if;
  -- The existing release guard archives the agreement, clears OTPs and excludes this worker.
  update public.jobs set status = 'PENDING', "workerId" = null, "acceptedAt" = null,
    "updatedAt" = now() at time zone 'UTC' where id = p_job;
  insert into public.partner_worker_releases("jobId","workerId",reason) values (p_job,p_worker,p_reason);
  return jsonb_build_object('status','RELEASED');
end;
$$;
revoke all on function public.partner_release_job(text,text,text) from public, anon, authenticated;
grant execute on function public.partner_release_job(text,text,text) to service_role;

-- Requeued jobs are not cancelled for the customer.
do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_guard_booked_price()'::regprocedure) into definition;
  if position('''Job cancelled''' in definition) = 0 then raise exception 'Release notification missing'; end if;
  execute replace(definition, '''Job cancelled''',
    'case when new.status::text = ''PENDING'' then ''Job released'' else ''Job cancelled'' end');
end;
$$;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160057' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160057', '202612160058');
end;
$$;
