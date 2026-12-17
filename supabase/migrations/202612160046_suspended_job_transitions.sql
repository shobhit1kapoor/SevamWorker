-- Lock the account before the worker, matching the suspension trigger's lock order.
-- This also protects callers that invoke the privileged RPC outside the Edge API.
do $migration$
declare definition text; anchor text;
begin
  select pg_get_functiondef('public.partner_worker_job_action(text,text,text,text)'::regprocedure) into definition;
  anchor := '  select coalesce("totalEarnings", 0) into v_previous_total from public.worker_profiles where id = p_worker_id for update;';
  if position(anchor in definition) = 0 then raise exception 'Job action lock anchor missing'; end if;
  definition := replace(definition, anchor,
    '  perform 1 from public.users u join public.worker_profiles w on w."userId" = u.id
    where w.id = p_worker_id and u."bannedAt" is null for share of u;
  if not found then raise exception ''Worker account unavailable''; end if;
' || anchor);
  execute definition;
end;
$migration$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160045' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  definition := replace(definition, '202612160045', '202612160046');
  definition := replace(definition, '''accountSuspensionGuard'',',
    '''suspendedJobGuard'', coalesce(position(''Worker account unavailable'' in
      pg_get_functiondef(to_regprocedure(''public.partner_worker_job_action(text,text,text,text)''))) > 0, false), ''accountSuspensionGuard'',');
  if position('suspendedJobGuard' in definition) = 0 then raise exception 'Job guard readiness check missing'; end if;
  execute definition;
end;
$migration$;
