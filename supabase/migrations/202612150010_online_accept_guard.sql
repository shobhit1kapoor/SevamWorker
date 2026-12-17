create or replace function public.partner_guard_online_job_accept()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_online boolean;
begin
  if old.status::text = 'PENDING'
    and new.status::text = 'ACCEPTED'
    and new."workerId" is not null then
    select "isOnline" into v_online
    from public.worker_profiles
    where id = new."workerId"
    for update;

    if v_online is not true then
      raise exception using message = 'Worker is offline';
    end if;
  end if;

  return new;
end;
$$;

revoke all on function public.partner_guard_online_job_accept() from public, anon, authenticated;
grant execute on function public.partner_guard_online_job_accept() to service_role;

drop trigger if exists partner_online_job_accept_guard on public.jobs;
create trigger partner_online_job_accept_guard
before update of status, "workerId" on public.jobs
for each row execute function public.partner_guard_online_job_accept();
