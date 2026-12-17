-- Explicit foreground location sharing, restricted to the current assignment.
alter table public.booking_assignments add column "sharedLat" double precision,
  add column "sharedLng" double precision, add column "sharedLocationMs" bigint;

create function public.partner_clear_reassigned_location() returns trigger language plpgsql
set search_path = public, pg_temp as $$
begin
  if new."workerId" is distinct from old."workerId" or new."workerStatus" in ('REQUESTED','REJECTED','RELEASED','CANCELLED') then
    new."sharedLat" := null; new."sharedLng" := null; new."sharedLocationMs" := null;
  end if;
  return new;
end;
$$;
create trigger partner_clear_reassigned_location before update on public.booking_assignments
for each row execute function public.partner_clear_reassigned_location();
revoke all on function public.partner_clear_reassigned_location() from public, anon, authenticated;

create function public.partner_share_job_location(p_worker text, p_job text, p_lat double precision, p_lng double precision)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
declare v_job public.jobs%rowtype; v_now bigint := floor(extract(epoch from clock_timestamp()) * 1000)::bigint;
begin
  if p_lat is null or p_lng is null or not (p_lat between -90 and 90 and p_lng between -180 and 180) then
    raise exception 'Invalid coordinates';
  end if;
  select * into v_job from public.jobs where id = p_job for update;
  if not found or v_job."workerId" is distinct from p_worker or v_job.status::text not in ('ACCEPTED','IN_PROGRESS') then
    raise exception 'Invalid active assignment';
  end if;
  perform 1 from public.booking_assignments where "jobId" = p_job and "workerId" = p_worker
    and "workerStatus" in ('ON_THE_WAY','ARRIVED','STARTED') for update;
  if not found then raise exception 'Invalid active assignment'; end if;
  update public.booking_assignments set "sharedLat" = p_lat, "sharedLng" = p_lng, "sharedLocationMs" = v_now
    where "jobId" = p_job and "workerId" = p_worker and coalesce("sharedLocationMs", 0) <= v_now - 10000
      and exists (select 1 from public.worker_profiles where id = p_worker and "isApproved" and "approvalStatus" = 'APPROVED');
  return found;
end;
$$;
revoke all on function public.partner_share_job_location(text,text,double precision,double precision) from public, anon, authenticated;
grant execute on function public.partner_share_job_location(text,text,double precision,double precision) to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160063' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160063', '202612160064');
end;
$$;
