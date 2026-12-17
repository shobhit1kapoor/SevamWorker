-- Shared customer accounts can be suspended without invalidating an existing JWT.
alter table public.users add column if not exists "bannedAt" timestamp;

create function public.partner_account_not_suspended()
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select auth.uid() is not null and not exists (
    select 1 from public.users where id = auth.uid()::text and "bannedAt" is not null
  )
$$;
revoke all on function public.partner_account_not_suspended() from public, anon;
grant execute on function public.partner_account_not_suspended() to authenticated, service_role;

create function public.partner_suspend_availability()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if new."bannedAt" is not null then
    update public.worker_profiles set "isOnline" = false, "onlineUntil" = null,
      "onlineSessionEndsAt" = null where "userId" = new.id;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_suspend_availability() from public, anon, authenticated;
create trigger partner_suspend_availability after insert or update of "bannedAt" on public.users
for each row execute function public.partner_suspend_availability();
update public.worker_profiles w set "isOnline" = false, "onlineUntil" = null, "onlineSessionEndsAt" = null
from public.users u where w."userId" = u.id and u."bannedAt" is not null;

create function public.partner_guard_suspended_availability()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if new."isOnline" is true and exists (
    select 1 from public.users where id = new."userId" and "bannedAt" is not null
  ) then raise exception 'Suspended accounts cannot go online'; end if;
  return new;
end;
$$;
revoke all on function public.partner_guard_suspended_availability() from public, anon, authenticated;
create trigger partner_guard_suspended_availability before insert or update of "isOnline" on public.worker_profiles
for each row execute function public.partner_guard_suspended_availability();

do $migration$
declare target text;
begin
  foreach target in array array['users', 'worker_profiles', 'jobs', 'booking_assignments',
    'worker_services', 'worker_payout_accounts', 'worker_kyc_documents'] loop
    execute format('create policy "Block suspended accounts" on public.%I as restrictive for all to authenticated using (public.partner_account_not_suspended()) with check (public.partner_account_not_suspended())', target);
  end loop;
end;
$migration$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_ensure_profile(text,text)'::regprocedure) into definition;
  if position('select * into v_user' in lower(definition)) = 0 then
    raise exception 'Partner bootstrap definition changed';
  end if;
  definition := replace(definition, '  select * into v_worker',
    '  if v_user."bannedAt" is not null then raise exception using errcode = ''P1002'', message = ''Account suspended''; end if;'
    || chr(10) || '  select * into v_worker');
  if position('P1002' in definition) = 0 then raise exception 'Suspension guard missing'; end if;
  execute definition;
end;
$migration$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160043' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  definition := replace(definition, '202612160043', '202612160044');
  definition := replace(definition, '''jobMetadataContract'',',
    '''accountSuspensionGuard'', to_regprocedure(''public.partner_account_not_suspended()'') is not null and
      (select count(*) = 7 from pg_policy where polname = ''Block suspended accounts''
       and polrelid in (''public.users''::regclass, ''public.worker_profiles''::regclass, ''public.jobs''::regclass,
       ''public.booking_assignments''::regclass, ''public.worker_services''::regclass,
       ''public.worker_payout_accounts''::regclass, ''public.worker_kyc_documents''::regclass)), ''jobMetadataContract'',');
  if position('accountSuspensionGuard' in definition) = 0 then raise exception 'Suspension readiness check missing'; end if;
  execute definition;
end;
$migration$;
