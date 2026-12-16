-- Legacy flags can disagree. Never assign a new job unless both indicate approval.
create function public.partner_guard_job_approval()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare v_approved boolean;
begin
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null then
    select "isApproved" is true and "approvalStatus" = 'APPROVED' into v_approved
      from public.worker_profiles where id = new."workerId" for update;
    if v_approved is not true then raise exception 'Worker is not approved'; end if;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_guard_job_approval() from public, anon, authenticated;
grant execute on function public.partner_guard_job_approval() to service_role;
create trigger partner_job_approval_guard before update of status, "workerId" on public.jobs
  for each row execute function public.partner_guard_job_approval();
