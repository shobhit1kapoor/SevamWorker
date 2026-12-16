-- Links are created only by a trusted operator after independent account verification.
create table public.partner_identity_links (
  auth_user_id uuid primary key references auth.users(id),
  sevam_user_id text not null unique references public.users(id),
  verification_reference text not null check (length(trim(verification_reference)) between 8 and 200),
  linked_at timestamptz not null default now()
);
alter table public.partner_identity_links enable row level security;
revoke all on public.partner_identity_links from public, anon, authenticated;
grant select, insert on public.partner_identity_links to service_role;

create function public.partner_link_verified_identity(p_auth_id uuid, p_sevam_id text, p_reference text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v_phone text; v_user public.users%rowtype;
begin
  perform pg_advisory_xact_lock(hashtextextended(p_auth_id::text, 0));
  select phone into v_phone from auth.users where id = p_auth_id and phone_confirmed_at is not null;
  select * into v_user from public.users where id = p_sevam_id for update;
  if not found or v_phone is null or v_user.phone is null or
    regexp_replace(v_phone, '^\+', '') <> regexp_replace(v_user.phone, '^\+', '') or
    v_user."bannedAt" is not null or p_auth_id::text = p_sevam_id or
    exists (select 1 from public.users where id = p_auth_id::text) then
    raise exception 'Identity cannot be linked';
  end if;
  insert into public.partner_identity_links(auth_user_id, sevam_user_id, verification_reference)
  values (p_auth_id, p_sevam_id, p_reference);
end;
$$;
revoke all on function public.partner_link_verified_identity(uuid,text,text) from public, anon, authenticated;
grant execute on function public.partner_link_verified_identity(uuid,text,text) to service_role;

create or replace function public.partner_ensure_profile(p_user_id text, p_phone text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v_user public.users%rowtype; v_worker public.worker_profiles%rowtype; v_id text;
begin
  if coalesce(p_user_id, '') = '' or coalesce(p_phone, '') = '' then
    raise exception 'Authenticated phone identity required';
  end if;
  perform pg_advisory_xact_lock(hashtextextended(p_phone, 1));
  perform pg_advisory_xact_lock(hashtextextended(p_user_id, 0));
  select sevam_user_id into v_id from public.partner_identity_links where auth_user_id::text = p_user_id;
  v_id := coalesce(v_id, p_user_id);
  select * into v_user from public.users where id = v_id;
  if found then
    if v_user."bannedAt" is not null then raise exception using errcode = 'P1002', message = 'Account suspended'; end if;
    if v_id <> p_user_id and regexp_replace(coalesce(v_user.phone, ''), '^\+', '') <> regexp_replace(p_phone, '^\+', '') then
      raise exception using errcode = 'P1001', message = 'Account linking required';
    end if;
  else
    if v_id <> p_user_id or exists (select 1 from public.users where phone = p_phone and id <> p_user_id) then
      raise exception using errcode = 'P1001', message = 'Account linking required';
    end if;
    insert into public.users(id, phone, "userType", "updatedAt")
    values (v_id, p_phone, 'WORKER', now() at time zone 'utc') returning * into v_user;
  end if;
  select * into v_worker from public.worker_profiles where "userId" = v_id;
  if not found then
    insert into public.worker_profiles("userId", skills, "isOnline", "isApproved", rating, "totalJobs", "totalEarnings", "lastLocUpdateMs", "updatedAt")
    values (v_id, '{}', false, false, 0, 0, 0, 0, now() at time zone 'utc') returning * into v_worker;
  end if;
  return jsonb_build_object('user', to_jsonb(v_user), 'worker', to_jsonb(v_worker));
end;
$$;
revoke all on function public.partner_ensure_profile(text,text) from public, anon, authenticated;
grant execute on function public.partner_ensure_profile(text,text) to service_role;

-- Support still authenticates the Supabase UUID; resolve only operator-approved links.
do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_support_reply(uuid,uuid,text,text,boolean)'::regprocedure) into definition;
  if position('"userId" = p_actor::text' in definition) = 0 then raise exception 'Support ownership definition changed'; end if;
  execute replace(definition, '"userId" = p_actor::text',
    '"userId" = coalesce((select sevam_user_id from public.partner_identity_links where auth_user_id = p_actor), p_actor::text)');
end;
$$;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160053' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160053', '202612160054');
end;
$$;
