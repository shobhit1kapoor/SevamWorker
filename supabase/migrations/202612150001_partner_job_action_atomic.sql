create or replace function public.partner_worker_job_action(
  p_worker_id text,
  p_job_id text,
  p_action text,
  p_otp text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_worker public.worker_profiles%rowtype;
  v_job public.jobs%rowtype;
  v_assignment public.booking_assignments%rowtype;
  v_action text := upper(coalesce(p_action, ''));
  v_now timestamp without time zone := now() at time zone 'utc';
  v_final_price numeric;
begin
  select * into v_worker
  from public.worker_profiles
  where id = p_worker_id
  for update;

  if not found then
    raise exception using message = 'Worker not found';
  end if;
  if coalesce(v_worker."isApproved", false) is not true
    and coalesce(v_worker."approvalStatus", '') <> 'APPROVED' then
    raise exception using message = 'Worker is not approved';
  end if;

  select * into v_job
  from public.jobs
  where id = p_job_id
  for update;

  if not found then
    raise exception using message = 'Job not found';
  end if;

  if v_action = 'REJECT' then
    if v_job."workerId" is not null or v_job.status::text <> 'PENDING' then
      raise exception using message = 'Job is already assigned';
    end if;
    insert into public.worker_job_rejections("workerId", "jobId")
    values (p_worker_id, p_job_id)
    on conflict ("workerId", "jobId") do nothing;
    return jsonb_build_object('status', 'REJECTED');
  end if;

  if v_action = 'ACCEPT' then
    if v_worker."isOnline" is not true then
      raise exception using message = 'Worker is offline';
    end if;
    if v_job."workerId" is not null or v_job.status::text <> 'PENDING' then
      raise exception using message = 'Job is already assigned';
    end if;

    update public.jobs
    set "workerId" = p_worker_id, status = 'ACCEPTED', "acceptedAt" = v_now, "updatedAt" = v_now
    where id = p_job_id;

    insert into public.booking_assignments("jobId", "workerId", "assignedAt", "acceptedAt", "workerStatus", "updatedAt")
    values (p_job_id, p_worker_id, v_now, v_now, 'ACCEPTED', v_now)
    on conflict ("jobId", "workerId") do update
      set "workerStatus" = 'ACCEPTED', "acceptedAt" = excluded."acceptedAt", "updatedAt" = excluded."updatedAt";
    return jsonb_build_object('status', 'ACCEPTED');
  end if;

  if v_job."workerId" is distinct from p_worker_id then
    raise exception using message = 'Job is not assigned to this worker';
  end if;

  select * into v_assignment
  from public.booking_assignments
  where "jobId" = p_job_id and "workerId" = p_worker_id
  for update;
  if not found then
    raise exception using message = 'Job is not assigned to this worker';
  end if;

  if v_action = 'ON_THE_WAY' then
    if v_assignment."workerStatus" <> 'ACCEPTED' or v_job.status::text <> 'ACCEPTED' then
      raise exception using message = 'Invalid job transition';
    end if;
    update public.booking_assignments
    set "workerStatus" = 'ON_THE_WAY', "onTheWayAt" = v_now, "updatedAt" = v_now
    where "jobId" = p_job_id and "workerId" = p_worker_id;
    return jsonb_build_object('status', 'ON_THE_WAY');
  end if;

  if v_action = 'ARRIVED' then
    if v_assignment."workerStatus" <> 'ON_THE_WAY' or v_job.status::text <> 'ACCEPTED' then
      raise exception using message = 'Invalid job transition';
    end if;
    update public.booking_assignments
    set "workerStatus" = 'ARRIVED', "arrivedAt" = v_now, "updatedAt" = v_now
    where "jobId" = p_job_id and "workerId" = p_worker_id;
    return jsonb_build_object('status', 'ARRIVED');
  end if;

  if v_action = 'START' then
    if v_assignment."workerStatus" <> 'ARRIVED' or v_job.status::text <> 'ACCEPTED' then
      raise exception using message = 'Invalid job transition';
    end if;
    if coalesce(v_job."startOtpCode", '') !~ '^\d{6}$'
      or coalesce(p_otp, '') !~ '^\d{6}$'
      or p_otp <> v_job."startOtpCode" then
      raise exception using message = 'Invalid customer start OTP';
    end if;
    update public.jobs
    set status = 'IN_PROGRESS', "startedAt" = v_now, "updatedAt" = v_now
    where id = p_job_id;
    update public.booking_assignments
    set "workerStatus" = 'STARTED', "startedAt" = v_now, "updatedAt" = v_now
    where "jobId" = p_job_id and "workerId" = p_worker_id;
    return jsonb_build_object('status', 'STARTED');
  end if;

  if v_action = 'COMPLETE' then
    if v_assignment."workerStatus" <> 'STARTED' or v_job.status::text <> 'IN_PROGRESS' then
      raise exception using message = 'Invalid job transition';
    end if;
    if coalesce(v_job."completionOtpCode", '') !~ '^\d{6}$'
      or coalesce(p_otp, '') !~ '^\d{6}$'
      or p_otp <> v_job."completionOtpCode" then
      raise exception using message = 'Invalid customer completion OTP';
    end if;

    v_final_price := coalesce(v_job."finalPrice", v_job."estimatedPrice", 0);
    update public.jobs
    set status = 'COMPLETED', "completedAt" = v_now, "finalPrice" = v_final_price, "updatedAt" = v_now
    where id = p_job_id;
    update public.booking_assignments
    set "workerStatus" = 'COMPLETED', "completedAt" = v_now, "updatedAt" = v_now
    where "jobId" = p_job_id and "workerId" = p_worker_id;
    update public.worker_profiles
    set "totalJobs" = coalesce("totalJobs", 0) + 1,
        "totalEarnings" = coalesce("totalEarnings", 0) + round(v_final_price * 0.8),
        "updatedAt" = v_now
    where id = p_worker_id;
    return jsonb_build_object('status', 'COMPLETED');
  end if;

  raise exception using message = 'Unsupported action';
end;
$$;

revoke all on function public.partner_worker_job_action(text, text, text, text) from public, anon, authenticated;
grant execute on function public.partner_worker_job_action(text, text, text, text) to service_role;
