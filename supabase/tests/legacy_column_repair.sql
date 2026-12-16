\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role authenticated;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$ select null::uuid $$;
create table public.worker_profiles (
  id text primary key, "userId" text, "isApproved" boolean, "isOnline" boolean
);
create table public.jobs (id text primary key);
create table public.booking_assignments ("jobId" text, "workerId" text);
create table public.worker_services (
  id text primary key, workerid text, "categoryId" text, "serviceId" text, "isActive" boolean
);
insert into public.worker_services values ('preserved', 'worker', null, null, true);
\ir ../migrations/202606080001_partner_backend.sql
\ir ../migrations/202606080001_partner_backend.sql
do $$
begin
  if not exists (select 1 from public.worker_services where id = 'preserved' and "workerId" = 'worker') then
    raise exception 'Legacy service record was lost';
  end if;
end;
$$;
rollback;
