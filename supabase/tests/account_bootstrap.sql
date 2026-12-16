\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create table public.users (id text primary key, phone text, "userType" text, "updatedAt" timestamp);
create table public.worker_profiles (
  id text primary key default gen_random_uuid()::text, "userId" text references public.users(id),
  skills text[], "isOnline" boolean, "isApproved" boolean, rating numeric,
  "totalJobs" integer, "totalEarnings" numeric, "lastLocUpdateMs" bigint, "updatedAt" timestamp
);
\ir ../migrations/202612160003_atomic_partner_bootstrap.sql
insert into public.users values ('existing', '+919000000001', 'CUSTOMER', now());
select public.partner_ensure_profile('existing', '+919000000001');
select public.partner_ensure_profile('existing', '+919000000001');
select public.partner_ensure_profile('new', '+919000000002');
do $$
begin
  if (select "userType" from public.users where id = 'existing') <> 'CUSTOMER' then
    raise exception 'Existing customer role changed';
  end if;
  if (select count(*) from public.worker_profiles where "userId" = 'existing') <> 1 then
    raise exception 'Repeated bootstrap created duplicate profiles';
  end if;
  if (select "userType" from public.users where id = 'new') <> 'WORKER' then
    raise exception 'New worker role missing';
  end if;
  if has_function_privilege('authenticated', 'public.partner_ensure_profile(text,text)', 'EXECUTE') then
    raise exception 'Client can call privileged bootstrap';
  end if;
end;
$$;
rollback;
