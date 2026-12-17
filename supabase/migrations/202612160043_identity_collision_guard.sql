create or replace function public.partner_ensure_profile(p_user_id text, p_phone text)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_user public.users%rowtype;
  v_worker public.worker_profiles%rowtype;
begin
  if coalesce(p_user_id, '') = '' or coalesce(p_phone, '') = '' then
    raise exception using message = 'Authenticated phone identity required';
  end if;
  perform pg_advisory_xact_lock(hashtextextended(p_phone, 1));
  perform pg_advisory_xact_lock(hashtextextended(p_user_id, 0));
  select * into v_user from public.users where id = p_user_id;
  if not found then
    -- Never link an independently created customer identity by phone alone.
    if exists (select 1 from public.users where phone = p_phone and id <> p_user_id) then
      raise exception using errcode = 'P1001', message = 'Account linking required';
    end if;
    begin
      insert into public.users (id, phone, "userType", "updatedAt")
      values (p_user_id, p_phone, 'WORKER', now() at time zone 'utc')
      returning * into v_user;
    exception when unique_violation then
      if exists (select 1 from public.users where phone = p_phone and id <> p_user_id) then
        raise exception using errcode = 'P1001', message = 'Account linking required';
      end if;
      raise;
    end;
  end if;
  select * into v_worker from public.worker_profiles where "userId" = p_user_id;
  if not found then
    insert into public.worker_profiles (
      "userId", skills, "isOnline", "isApproved", rating, "totalJobs", "totalEarnings", "lastLocUpdateMs", "updatedAt"
    ) values (
      p_user_id, '{}', false, false, 0, 0, 0, 0, now() at time zone 'utc'
    ) returning * into v_worker;
  end if;
  return jsonb_build_object('user', to_jsonb(v_user), 'worker', to_jsonb(v_worker));
end;
$$;
revoke all on function public.partner_ensure_profile(text, text) from public, anon, authenticated;
grant execute on function public.partner_ensure_profile(text, text) to service_role;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160042' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  definition := replace(definition, '202612160042', '202612160043');
  execute definition;
end;
$migration$;
