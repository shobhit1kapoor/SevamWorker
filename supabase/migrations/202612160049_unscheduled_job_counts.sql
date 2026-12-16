-- Immediate customer bookings have no scheduledAt; use their creation time.
create or replace function public.partner_worker_earnings(p_worker_id text)
returns jsonb language sql security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
    'totalEarnings', coalesce(sum("workerAmount"), 0),
    'todayEarnings', coalesce(sum("workerAmount") filter (where "completedAt" >= date_trunc('day', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata'), 0),
    'weeklyEarnings', coalesce(sum("workerAmount") filter (where "completedAt" >= date_trunc('week', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata'), 0),
    'todayJobs', (select count(*) from public.jobs where "workerId" = p_worker_id and status::text <> 'CANCELLED'
      and coalesce("scheduledAt", "createdAt") >= (date_trunc('day', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata') at time zone 'UTC'
      and coalesce("scheduledAt", "createdAt") < ((date_trunc('day', now() at time zone 'Asia/Kolkata') + interval '1 day') at time zone 'Asia/Kolkata') at time zone 'UTC')
  ) from public.partner_job_earnings where "workerId" = p_worker_id and "completedAt" is not null;
$$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160048' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160048', '202612160049');
end;
$migration$;
