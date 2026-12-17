\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create table public.worker_profiles (id text primary key, "approvalStatus" text, "notificationPreferences" jsonb default '{}');
create table public.jobs (id text primary key, "workerId" text, status text);
create table public.booking_assignments ("jobId" text, "workerId" text, "workerStatus" text);
\ir ../migrations/202612150016_partner_inbox.sql
insert into public.worker_profiles (id, "approvalStatus") values ('w1', 'UNDER_REVIEW'), ('w2', 'UNDER_REVIEW');
update public.worker_profiles set "approvalStatus" = 'APPROVED' where id = 'w1';
insert into public.jobs values ('j1', 'w1', 'IN_PROGRESS');
insert into public.booking_assignments values ('j1', 'w1', 'ACCEPTED');
update public.booking_assignments set "workerStatus" = 'ON_THE_WAY' where "jobId" = 'j1';
update public.jobs set status = 'COMPLETED' where id = 'j1';
update public.worker_profiles set "notificationPreferences" = '{"accountUpdates":false,"earnings":false,"jobUpdates":false}' where id = 'w2';
update public.worker_profiles set "approvalStatus" = 'REJECTED' where id = 'w2';
insert into public.jobs values ('j2', 'w2', 'IN_PROGRESS');
update public.jobs set status = 'COMPLETED' where id = 'j2';
insert into public.booking_assignments values ('j2', 'w2', 'ACCEPTED');
update public.booking_assignments set "workerStatus" = 'STARTED' where "jobId" = 'j2';
update public.jobs set status = 'IN_PROGRESS' where id = 'j1';
update public.jobs set status = 'COMPLETED' where id = 'j1';
do $$
begin
  if (select count(*) from public.partner_inbox where "workerId" = 'w1') <> 3 then
    raise exception 'Expected approval, progress and deduplicated completion events';
  end if;
  if exists (select 1 from public.partner_inbox where "workerId" = 'w2') then
    raise exception 'Notification assigned to wrong worker';
  end if;
  if has_table_privilege('authenticated', 'public.partner_inbox', 'SELECT') then
    raise exception 'Client has direct inbox access';
  end if;
end;
$$;
rollback;
