-- Remove coordinates when work ends, and expire abandoned assignment data.
create or replace function public.partner_clear_reassigned_location() returns trigger language plpgsql
set search_path = public, pg_temp as $$
begin
  if new."workerId" is distinct from old."workerId" or new."workerStatus" in ('REQUESTED','REJECTED','RELEASED','CANCELLED','COMPLETED') then
    new."sharedLat" := null; new."sharedLng" := null; new."sharedLocationMs" := null;
  end if;
  return new;
end;
$$;

create function public.partner_expire_job_locations() returns integer language plpgsql security definer
set search_path = public, pg_temp as $$
declare removed integer;
begin
  update public.booking_assignments set "sharedLat" = null, "sharedLng" = null, "sharedLocationMs" = null
    where "sharedLocationMs" < floor(extract(epoch from clock_timestamp() - interval '24 hours') * 1000)::bigint;
  get diagnostics removed = row_count;
  return removed;
end;
$$;
revoke all on function public.partner_expire_job_locations() from public, anon, authenticated;
grant execute on function public.partner_expire_job_locations() to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160064' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160064', '202612160065');
end;
$$;
