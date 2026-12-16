alter table public.worker_profiles add column if not exists "onlineUntil" timestamptz;
alter table public.worker_profiles add column if not exists "onlineSessionEndsAt" timestamptz;

-- Existing online flags have no known start time. Require a fresh opt-in.
update public.worker_profiles set "isOnline" = false
where "isOnline" is true and "onlineUntil" is null;

create or replace function public.partner_guard_online_job_accept()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_online boolean;
  v_until timestamptz;
begin
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null then
    select "isOnline", "onlineUntil" into v_online, v_until
    from public.worker_profiles where id = new."workerId" for update;
    if v_online is not true or v_until is null or v_until <= now() then
      raise exception using message = 'Worker is offline';
    end if;
  end if;
  return new;
end;
$$;

revoke all on function public.partner_guard_online_job_accept() from public, anon, authenticated;
grant execute on function public.partner_guard_online_job_accept() to service_role;
