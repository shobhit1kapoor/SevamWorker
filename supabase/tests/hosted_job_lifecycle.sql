-- Staging only. The inner exception rolls back all fixture changes even if the
-- management API commits the enclosing statement.
do $$
declare
  suffix text := gen_random_uuid()::text;
  customer text := 'smoke-c-' || suffix;
  worker_user text := 'smoke-w-' || suffix;
  worker text := 'smoke-p-' || suffix;
  job text := 'smoke-j-' || suffix;
  result jsonb;
begin
  begin
  insert into public.users(id,phone,"userType","updatedAt") values
    (customer, 'smoke-c-' || suffix, 'CUSTOMER', now()),
    (worker_user, 'smoke-w-' || suffix, 'WORKER', now());
  insert into public.worker_profiles(id,"userId","isApproved","approvalStatus","isOnline","onlineUntil",
    "primaryCategory",city,area,"workPreferences","updatedAt")
  values(worker,worker_user,true,'APPROVED',true,now() + interval '1 hour',
    'Plumber','Mumbai','Test Area','{"serviceArea":"Test Area"}',now());
  insert into public.worker_services("workerId","categoryName","serviceName","skillName")
    values(worker,'Plumber','Tap repair','Tap repair');
  insert into public.partner_earning_policy(singleton,worker_basis_points) values(true,8000)
    on conflict(singleton) do update set worker_basis_points = excluded.worker_basis_points;
  insert into public.jobs(id,"customerId",type,"serviceName",city,area,description,address,lat,lng,"estimatedPrice","updatedAt")
    values(job,customer,'PLUMBING','Tap repair','Mumbai','Test Area','Synthetic','Synthetic',0,0,1000,now());
  perform public.partner_accept_quoted_job(worker,job,1000,8000);
  perform public.partner_release_job(worker,job,'TRAVEL_ISSUE');
  if not exists (select 1 from public.partner_worker_releases where "jobId" = job and "workerId" = worker)
    or not exists (select 1 from public.notifications where "jobId" = job and "userId" = customer and title = 'Finding a new partner')
    or not exists (select 1 from public.jobs where id = job and status::text = 'PENDING' and "workerId" is null) then
    raise exception 'Release did not requeue';
  end if;
  begin
    perform public.partner_accept_quoted_job(worker,job,1000,8000);
    raise exception 'Released worker reclaimed job';
  exception when others then if sqlerrm <> 'Worker already rejected this job' then raise; end if; end;
  -- Use a separate job to verify the full completion lifecycle.
  job := 'smoke-complete-' || suffix;
  insert into public.jobs(id,"customerId",type,"serviceName",city,area,description,address,lat,lng,"estimatedPrice","updatedAt")
    values(job,customer,'PLUMBING','Tap repair','Mumbai','Test Area','Synthetic','Synthetic',0,0,1000,now());
  perform public.partner_accept_quoted_job(worker,job,1000,8000);
  perform public.partner_nonaccept_job_action(worker,job,'ON_THE_WAY','');
  if not public.partner_share_job_location(worker,job,18.5,73.8) then raise exception 'Location not shared'; end if;
  if public.partner_share_job_location(worker,job,18.6,73.9) then raise exception 'Location throttle failed'; end if;
  begin
    perform public.partner_share_job_location('other-worker',job,18.5,73.8);
    raise exception 'Other worker shared location';
  exception when others then if sqlerrm <> 'Invalid active assignment' then raise; end if; end;
  begin
    perform public.partner_share_job_location(worker,job,91,73.8);
    raise exception 'Invalid coordinates accepted';
  exception when others then if sqlerrm <> 'Invalid coordinates' then raise; end if; end;
  update public.booking_assignments set "sharedLocationMs" = 1 where "jobId" = job;
  perform public.partner_expire_job_locations();
  if exists (select 1 from public.booking_assignments where "jobId" = job and "sharedLat" is not null) then
    raise exception 'Expired location retained';
  end if;
  if not public.partner_share_job_location(worker,job,18.5,73.8) then raise exception 'Location not reshared'; end if;
  perform public.partner_nonaccept_job_action(worker,job,'ARRIVED','');
  result := public.partner_nonaccept_job_action(worker,job,'START','000000');
  if result->>'error' is null then raise exception 'Missing start OTP was accepted'; end if;
  perform public.partner_issue_customer_job_otp(customer,job,'START','123456');
  result := public.partner_nonaccept_job_action(worker,job,'START','000000');
  if result->>'error' is null then raise exception 'Invalid start OTP was accepted'; end if;
  perform public.partner_nonaccept_job_action(worker,job,'START','123456');
  perform public.partner_issue_customer_job_otp(customer,job,'COMPLETION','654321');
  result := public.partner_nonaccept_job_action(worker,job,'COMPLETE','000000');
  if result->>'error' is null then raise exception 'Invalid completion OTP was accepted'; end if;
  perform public.partner_nonaccept_job_action(worker,job,'COMPLETE','654321');
  if exists (select 1 from public.booking_assignments where "jobId" = job and "sharedLat" is not null) then
    raise exception 'Completed location retained';
  end if;
  if not exists (select 1 from public.partner_job_earnings where "jobId" = job and "workerAmount" = 800) then
    raise exception 'Incorrect earnings';
  end if;
  raise exception using errcode = 'P1999', message = 'rollback synthetic fixture';
  exception when sqlstate 'P1999' then null;
  end;
end $$;
