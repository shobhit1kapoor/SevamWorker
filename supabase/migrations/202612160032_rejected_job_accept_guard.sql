create function public.partner_guard_rejected_job_accept()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null
    and exists (select 1 from public.worker_job_rejections
      where "workerId" = new."workerId" and "jobId" = new.id) then
    raise exception 'Worker already rejected this job';
  end if;
  return new;
end;
$$;
revoke all on function public.partner_guard_rejected_job_accept() from public, anon, authenticated;
create trigger partner_rejected_job_accept_guard before update of status, "workerId" on public.jobs
for each row execute function public.partner_guard_rejected_job_accept();
