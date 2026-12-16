-- Shared customer routes must not bypass the partner OTP transition flow.
create function public.partner_guard_otp_transition()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null
    and exists (select 1 from public.worker_profiles where id = new."workerId" and "primaryCategory" is not null)
    and current_setting('sevam.partner_verified_transition', true) is distinct from 'on' then
    raise exception 'Partner job requires quoted acceptance';
  end if;
  if new.status::text in ('IN_PROGRESS', 'COMPLETED') and new.status is distinct from old.status
    and exists (select 1 from public.partner_job_earnings where "jobId" = old.id)
    and current_setting('sevam.partner_verified_transition', true) is distinct from 'on' then
    raise exception 'Partner job requires customer OTP verification';
  end if;
  return new;
end;
$$;

create or replace function public.partner_accept_quoted_job(p_worker_id text, p_job_id text, p_price numeric, p_basis_points integer)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v_price numeric; v_rate integer; previous text := current_setting('sevam.partner_verified_transition', true); result jsonb;
begin
  perform 1 from public.users u join public.worker_profiles w on w."userId" = u.id
    where w.id = p_worker_id and u."bannedAt" is null for share of u;
  if not found then raise exception 'Worker account unavailable'; end if;
  perform 1 from public.worker_profiles where id = p_worker_id for update;
  if (select "isOnline" and "onlineUntil" > now() from public.worker_profiles where id = p_worker_id) is not true then
    raise exception 'Worker is offline';
  end if;
  select coalesce("finalPrice", "estimatedPrice") into v_price from public.jobs where id = p_job_id for update;
  if not found then raise exception 'Job not found'; end if;
  select worker_basis_points into v_rate from public.partner_earning_policy where singleton for share;
  if v_rate is null then raise exception 'Partner earnings policy is not configured'; end if;
  if p_price is null or p_basis_points is null or v_price is distinct from p_price or v_rate <> p_basis_points then
    raise exception 'Job quote changed';
  end if;
  perform set_config('sevam.partner_verified_transition', 'on', true);
  result := public.partner_worker_job_action(p_worker_id, p_job_id, 'ACCEPT', '');
  perform set_config('sevam.partner_verified_transition', coalesce(previous, 'off'), true);
  return result;
end;
$$;
revoke all on function public.partner_guard_otp_transition() from public, anon, authenticated;
create trigger partner_guard_otp_transition before update of status on public.jobs
for each row execute function public.partner_guard_otp_transition();

create or replace function public.partner_nonaccept_job_action(p_worker_id text, p_job_id text, p_action text, p_otp text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare previous text := current_setting('sevam.partner_verified_transition', true); result jsonb;
begin
  if upper(coalesce(p_action, '')) = 'ACCEPT' then raise exception 'Job quote changed'; end if;
  -- The inner action validates the OTP before changing the job status.
  perform set_config('sevam.partner_verified_transition', 'on', true);
  result := public.partner_worker_job_action(p_worker_id, p_job_id, p_action, p_otp);
  perform set_config('sevam.partner_verified_transition', coalesce(previous, 'off'), true);
  return result;
end;
$$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160049' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160049', '202612160050');
end;
$migration$;
