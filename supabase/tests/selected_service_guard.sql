\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create table public.worker_profiles (
  id text primary key, "primaryCategory" text, city text, area text, "workPreferences" jsonb,
  "isApproved" boolean default true, "approvalStatus" text default 'APPROVED'
);
create table public.worker_services (
  "workerId" text, "categoryName" text, "serviceName" text, "skillName" text, "isActive" boolean
);
create table public.jobs (
  id text primary key, status text, "workerId" text, type text, city text, area text, "serviceName" text
);
\ir ../migrations/202612150015_require_selected_job_service.sql
\ir ../migrations/202612160028_require_full_service_phrase.sql
\ir ../migrations/202612160029_service_phrase_boundaries.sql
\ir ../migrations/202612160037_strict_job_approval.sql
create trigger eligibility before update of status, "workerId" on public.jobs
for each row execute function public.partner_guard_job_accept_eligibility();
insert into public.worker_profiles(id, "primaryCategory", city, area, "workPreferences")
  values ('w1', 'Plumber', 'Gurugram', 'Sector 45', '{}');
insert into public.worker_services values ('w1', 'Plumber', 'Tap repair', 'Tap repair', true);
insert into public.jobs values
  ('valid', 'PENDING', null, 'PLUMBING', 'Gurugram', 'Sector 45', 'Tap repair'),
  ('missing', 'PENDING', null, 'PLUMBING', 'Gurugram', 'Sector 45', null),
  ('wrong', 'PENDING', null, 'PLUMBING', 'Gurugram', 'Sector 45', 'Toilet repair'),
  ('generic', 'PENDING', null, 'PLUMBING', 'Gurugram', 'Sector 45', 'repair'),
  ('inactive', 'PENDING', null, 'PLUMBING', 'Gurugram', 'Sector 45', 'Tap repair');
update public.jobs set status = 'ACCEPTED', "workerId" = 'w1' where id = 'valid';
do $$
declare job_id text;
begin
  foreach job_id in array array['missing', 'wrong', 'generic'] loop
    begin
      update public.jobs set status = 'ACCEPTED', "workerId" = 'w1' where id = job_id;
      raise exception 'Unexpected acceptance: %', job_id;
    exception when raise_exception then
      if sqlerrm <> 'Job is outside the worker selected services' then raise; end if;
    end;
  end loop;
  update public.worker_profiles set "isApproved" = false where id = 'w1';
  begin
    update public.jobs set status = 'ACCEPTED', "workerId" = 'w1' where id = 'inactive';
    raise exception 'Unexpected acceptance with inconsistent approval';
  exception when raise_exception then
    if sqlerrm <> 'Worker is not approved' then raise; end if;
  end;
  update public.worker_profiles set "isApproved" = true, "approvalStatus" = 'UNDER_REVIEW' where id = 'w1';
  begin
    update public.jobs set status = 'ACCEPTED', "workerId" = 'w1' where id = 'inactive';
    raise exception 'Unexpected acceptance without approved status';
  exception when raise_exception then
    if sqlerrm <> 'Worker is not approved' then raise; end if;
  end;
  update public.worker_profiles set "approvalStatus" = 'APPROVED' where id = 'w1';
  update public.worker_services set "isActive" = false;
  begin
    update public.jobs set status = 'ACCEPTED', "workerId" = 'w1' where id = 'inactive';
    raise exception 'Unexpected acceptance without active services';
  exception when raise_exception then
    if sqlerrm <> 'Job is outside the worker selected services' then raise; end if;
  end;
end;
$$;
rollback;
