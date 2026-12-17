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
  -- Serialize first-login requests for the same authenticated identity.
  perform pg_advisory_xact_lock(hashtextextended(p_user_id, 0));
  select * into v_user from public.users where id = p_user_id;
  if not found then
    insert into public.users (id, phone, "userType", "updatedAt")
    values (p_user_id, p_phone, 'WORKER', now() at time zone 'utc')
    returning * into v_user;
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
