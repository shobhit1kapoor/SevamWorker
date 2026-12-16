set search_path = public, extensions, pg_temp;

create table if not exists public.worker_job_otp_secrets (
  "jobId" text primary key references public.jobs(id) on delete cascade,
  "startOtpHash" text,
  "completionOtpHash" text,
  "startRequestedAt" timestamp without time zone,
  "completionRequestedAt" timestamp without time zone,
  "startRequestDate" date,
  "completionRequestDate" date,
  "startRequestCount" integer not null default 0,
  "completionRequestCount" integer not null default 0,
  "startAttemptCount" integer not null default 0,
  "completionAttemptCount" integer not null default 0
);

alter table public.worker_job_otp_secrets enable row level security;
revoke all on public.worker_job_otp_secrets from public, anon, authenticated;
grant all on public.worker_job_otp_secrets to service_role;

insert into public.worker_job_otp_secrets (
  "jobId", "startOtpHash", "completionOtpHash", "startRequestedAt", "completionRequestedAt"
)
select id,
  case when "startOtpCode" ~ '^\d{6}$' then crypt("startOtpCode", gen_salt('bf')) end,
  case when "completionOtpCode" ~ '^\d{6}$' then crypt("completionOtpCode", gen_salt('bf')) end,
  case when "startOtpCode" ~ '^\d{6}$' then now() at time zone 'utc' end,
  case when "completionOtpCode" ~ '^\d{6}$' then now() at time zone 'utc' end
from public.jobs
where coalesce("startOtpCode", '') <> '' or coalesce("completionOtpCode", '') <> ''
on conflict ("jobId") do nothing;

alter table public.jobs drop column if exists "startOtpCode";
alter table public.jobs drop column if exists "completionOtpCode";

create or replace function public.partner_issue_customer_job_otp(
  p_customer_id text,
  p_job_id text,
  p_otp_kind text,
  p_code text
)
returns void
language plpgsql
security definer
set search_path = public, extensions, pg_temp
as $$
declare
  v_job public.jobs%rowtype;
  v_assignment public.booking_assignments%rowtype;
  v_secrets public.worker_job_otp_secrets%rowtype;
  v_now timestamp without time zone := now() at time zone 'utc';
  v_today date := (now() at time zone 'utc')::date;
  v_last_requested_at timestamp without time zone;
  v_request_date date;
  v_request_count integer;
begin
  if p_otp_kind not in ('START', 'COMPLETION') or coalesce(p_code, '') !~ '^\d{6}$' then
    raise exception using message = 'Invalid OTP request';
  end if;

  select * into v_job from public.jobs where id = p_job_id for update;
  if not found or v_job."customerId" is distinct from p_customer_id then
    raise exception using message = 'Job not found';
  end if;
  if v_job."workerId" is null then
    raise exception using message = 'Job has no assigned worker';
  end if;

  select * into v_assignment
  from public.booking_assignments
  where "jobId" = p_job_id and "workerId" = v_job."workerId"
  for update;
  if not found then
    raise exception using message = 'Job assignment not found';
  end if;

  if p_otp_kind = 'START' and (v_job.status::text <> 'ACCEPTED' or v_assignment."workerStatus" <> 'ARRIVED') then
    raise exception using message = 'Start OTP is available after the worker arrives';
  end if;
  if p_otp_kind = 'COMPLETION' and (v_job.status::text <> 'IN_PROGRESS' or v_assignment."workerStatus" <> 'STARTED') then
    raise exception using message = 'Completion OTP is available after work starts';
  end if;

  insert into public.worker_job_otp_secrets ("jobId") values (p_job_id)
  on conflict ("jobId") do nothing;
  select * into v_secrets from public.worker_job_otp_secrets where "jobId" = p_job_id for update;

  if p_otp_kind = 'START' then
    v_last_requested_at := v_secrets."startRequestedAt";
    v_request_date := v_secrets."startRequestDate";
    v_request_count := case when v_request_date = v_today then v_secrets."startRequestCount" else 0 end;
  else
    v_last_requested_at := v_secrets."completionRequestedAt";
    v_request_date := v_secrets."completionRequestDate";
    v_request_count := case when v_request_date = v_today then v_secrets."completionRequestCount" else 0 end;
  end if;

  if v_last_requested_at > v_now - interval '60 seconds' then
    raise exception using message = 'Please wait before requesting another OTP';
  end if;
  if v_request_count >= 5 then
    raise exception using message = 'OTP request limit reached for today';
  end if;

  if p_otp_kind = 'START' then
    update public.worker_job_otp_secrets
    set "startOtpHash" = crypt(p_code, gen_salt('bf')),
        "startRequestedAt" = v_now,
        "startRequestDate" = v_today,
        "startRequestCount" = v_request_count + 1,
        "startAttemptCount" = 0
    where "jobId" = p_job_id;
  else
    update public.worker_job_otp_secrets
    set "completionOtpHash" = crypt(p_code, gen_salt('bf')),
        "completionRequestedAt" = v_now,
        "completionRequestDate" = v_today,
        "completionRequestCount" = v_request_count + 1,
        "completionAttemptCount" = 0
    where "jobId" = p_job_id;
  end if;
end;
$$;

revoke all on function public.partner_issue_customer_job_otp(text, text, text, text) from public, anon, authenticated;
grant execute on function public.partner_issue_customer_job_otp(text, text, text, text) to service_role;

create or replace function public.partner_worker_job_action(
  p_worker_id text,
  p_job_id text,
  p_action text,
  p_otp text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions, pg_temp
as $$
declare
  v_worker public.worker_profiles%rowtype;
  v_job public.jobs%rowtype;
  v_assignment public.booking_assignments%rowtype;
  v_otp_secrets public.worker_job_otp_secrets%rowtype;
  v_action text := upper(coalesce(p_action, ''));
  v_now timestamp without time zone := now() at time zone 'utc';
  v_final_price numeric;
begin
  select * into v_worker from public.worker_profiles where id = p_worker_id for update;
  if not found then raise exception using message = 'Worker not found'; end if;
  if coalesce(v_worker."isApproved", false) is not true and coalesce(v_worker."approvalStatus", '') <> 'APPROVED' then
    raise exception using message = 'Worker is not approved';
  end if;

  select * into v_job from public.jobs where id = p_job_id for update;
  if not found then raise exception using message = 'Job not found'; end if;

  if v_action = 'REJECT' then
    if v_job."workerId" is not null or v_job.status::text <> 'PENDING' then
      raise exception using message = 'Job is already assigned';
    end if;
    insert into public.worker_job_rejections("workerId", "jobId") values (p_worker_id, p_job_id)
    on conflict ("workerId", "jobId") do nothing;
    return jsonb_build_object('status', 'REJECTED');
  end if;

  if v_action = 'ACCEPT' then
    if v_job."workerId" is not null or v_job.status::text <> 'PENDING' then
      raise exception using message = 'Job is already assigned';
    end if;
    update public.jobs set "workerId" = p_worker_id, status = 'ACCEPTED', "acceptedAt" = v_now, "updatedAt" = v_now where id = p_job_id;
    insert into public.booking_assignments("jobId", "workerId", "assignedAt", "acceptedAt", "workerStatus", "updatedAt")
    values (p_job_id, p_worker_id, v_now, v_now, 'ACCEPTED', v_now)
    on conflict ("jobId", "workerId") do update
      set "workerStatus" = 'ACCEPTED', "acceptedAt" = excluded."acceptedAt", "updatedAt" = excluded."updatedAt";
    return jsonb_build_object('status', 'ACCEPTED');
  end if;

  if v_job."workerId" is distinct from p_worker_id then raise exception using message = 'Job is not assigned to this worker'; end if;
  select * into v_assignment from public.booking_assignments
  where "jobId" = p_job_id and "workerId" = p_worker_id for update;
  if not found then raise exception using message = 'Job is not assigned to this worker'; end if;

  if v_action = 'ON_THE_WAY' then
    if v_assignment."workerStatus" <> 'ACCEPTED' or v_job.status::text <> 'ACCEPTED' then raise exception using message = 'Invalid job transition'; end if;
    update public.booking_assignments set "workerStatus" = 'ON_THE_WAY', "onTheWayAt" = v_now, "updatedAt" = v_now where "jobId" = p_job_id and "workerId" = p_worker_id;
    return jsonb_build_object('status', 'ON_THE_WAY');
  end if;

  if v_action = 'ARRIVED' then
    if v_assignment."workerStatus" <> 'ON_THE_WAY' or v_job.status::text <> 'ACCEPTED' then raise exception using message = 'Invalid job transition'; end if;
    update public.booking_assignments set "workerStatus" = 'ARRIVED', "arrivedAt" = v_now, "updatedAt" = v_now where "jobId" = p_job_id and "workerId" = p_worker_id;
    return jsonb_build_object('status', 'ARRIVED');
  end if;

  if v_action = 'START' then
    if v_assignment."workerStatus" <> 'ARRIVED' or v_job.status::text <> 'ACCEPTED' then raise exception using message = 'Invalid job transition'; end if;
    select * into v_otp_secrets from public.worker_job_otp_secrets where "jobId" = p_job_id for update;
    if not found or coalesce(v_otp_secrets."startOtpHash", '') = ''
      or v_otp_secrets."startRequestedAt" < v_now - interval '5 minutes' then
      return jsonb_build_object('error', 'Customer start OTP is missing or expired');
    end if;
    if v_otp_secrets."startAttemptCount" >= 5 then
      return jsonb_build_object('error', 'Too many customer start OTP attempts');
    end if;
    if coalesce(p_otp, '') !~ '^\d{6}$' or crypt(p_otp, v_otp_secrets."startOtpHash") <> v_otp_secrets."startOtpHash" then
      update public.worker_job_otp_secrets set "startAttemptCount" = "startAttemptCount" + 1 where "jobId" = p_job_id;
      return jsonb_build_object('error', 'Invalid customer start OTP');
    end if;
    update public.jobs set status = 'IN_PROGRESS', "startedAt" = v_now, "updatedAt" = v_now where id = p_job_id;
    update public.booking_assignments set "workerStatus" = 'STARTED', "startedAt" = v_now, "updatedAt" = v_now where "jobId" = p_job_id and "workerId" = p_worker_id;
    update public.worker_job_otp_secrets set "startOtpHash" = null where "jobId" = p_job_id;
    return jsonb_build_object('status', 'STARTED');
  end if;

  if v_action = 'COMPLETE' then
    if v_assignment."workerStatus" <> 'STARTED' or v_job.status::text <> 'IN_PROGRESS' then raise exception using message = 'Invalid job transition'; end if;
    select * into v_otp_secrets from public.worker_job_otp_secrets where "jobId" = p_job_id for update;
    if not found or coalesce(v_otp_secrets."completionOtpHash", '') = ''
      or v_otp_secrets."completionRequestedAt" < v_now - interval '5 minutes' then
      return jsonb_build_object('error', 'Customer completion OTP is missing or expired');
    end if;
    if v_otp_secrets."completionAttemptCount" >= 5 then
      return jsonb_build_object('error', 'Too many customer completion OTP attempts');
    end if;
    if coalesce(p_otp, '') !~ '^\d{6}$' or crypt(p_otp, v_otp_secrets."completionOtpHash") <> v_otp_secrets."completionOtpHash" then
      update public.worker_job_otp_secrets set "completionAttemptCount" = "completionAttemptCount" + 1 where "jobId" = p_job_id;
      return jsonb_build_object('error', 'Invalid customer completion OTP');
    end if;
    v_final_price := coalesce(v_job."finalPrice", v_job."estimatedPrice", 0);
    update public.jobs set status = 'COMPLETED', "completedAt" = v_now, "finalPrice" = v_final_price, "updatedAt" = v_now where id = p_job_id;
    update public.booking_assignments set "workerStatus" = 'COMPLETED', "completedAt" = v_now, "updatedAt" = v_now where "jobId" = p_job_id and "workerId" = p_worker_id;
    update public.worker_profiles set "totalJobs" = coalesce("totalJobs", 0) + 1, "totalEarnings" = coalesce("totalEarnings", 0) + round(v_final_price * 0.8), "updatedAt" = v_now where id = p_worker_id;
    delete from public.worker_job_otp_secrets where "jobId" = p_job_id;
    return jsonb_build_object('status', 'COMPLETED');
  end if;

  raise exception using message = 'Unsupported action';
end;
$$;

revoke all on function public.partner_worker_job_action(text, text, text, text) from public, anon, authenticated;
grant execute on function public.partner_worker_job_action(text, text, text, text) to service_role;

reset search_path;
