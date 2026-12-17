-- Reconcile deployments made before the null-status guard was tightened.
do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_release_job(text,text,text)'::regprocedure) into definition;
  definition := replace(definition,
    'a."workerStatus" not in (''ACCEPTED'',''ON_THE_WAY'',''ARRIVED'')',
    '(a."workerStatus" in (''ACCEPTED'',''ON_THE_WAY'',''ARRIVED'')) is not true');
  if position('(a."workerStatus" in (''ACCEPTED'',''ON_THE_WAY'',''ARRIVED'')) is not true' in definition) = 0 then
    raise exception 'Release status guard missing';
  end if;
  execute definition;
end;
$$;
do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160058' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160058', '202612160059');
end;
$$;
