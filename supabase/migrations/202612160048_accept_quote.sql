-- Serialize quote validation with acceptance and the commission snapshot.
create function public.partner_accept_quoted_job(p_worker_id text, p_job_id text, p_price numeric, p_basis_points integer)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v_price numeric; v_rate integer;
begin
  perform 1 from public.users u join public.worker_profiles w on w."userId" = u.id
    where w.id = p_worker_id and u."bannedAt" is null for share of u;
  if not found then raise exception 'Worker account unavailable'; end if;
  perform 1 from public.worker_profiles where id = p_worker_id for update;
  select coalesce("finalPrice", "estimatedPrice") into v_price from public.jobs where id = p_job_id for update;
  if not found then raise exception 'Job not found'; end if;
  select worker_basis_points into v_rate from public.partner_earning_policy where singleton for share;
  if v_rate is null then raise exception 'Partner earnings policy is not configured'; end if;
  if p_price is null or p_basis_points is null or v_price is distinct from p_price or v_rate <> p_basis_points then
    raise exception 'Job quote changed';
  end if;
  return public.partner_worker_job_action(p_worker_id, p_job_id, 'ACCEPT', '');
end;
$$;
revoke all on function public.partner_accept_quoted_job(text,text,numeric,integer) from public, anon, authenticated;
grant execute on function public.partner_accept_quoted_job(text,text,numeric,integer) to service_role;

-- The unquoted entry point must not be callable by the Edge service role.
create function public.partner_nonaccept_job_action(p_worker_id text, p_job_id text, p_action text, p_otp text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if upper(coalesce(p_action, '')) = 'ACCEPT' then raise exception 'Job quote changed'; end if;
  return public.partner_worker_job_action(p_worker_id, p_job_id, p_action, p_otp);
end;
$$;
revoke all on function public.partner_nonaccept_job_action(text,text,text,text) from public, anon, authenticated;
grant execute on function public.partner_nonaccept_job_action(text,text,text,text) to service_role;
revoke execute on function public.partner_worker_job_action(text,text,text,text) from service_role;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160047' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160047', '202612160048');
end;
$migration$;
