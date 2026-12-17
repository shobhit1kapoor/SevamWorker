-- Aggregate-only operator health. Never return job, worker or document identifiers.
create function public.partner_operations_health()
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
    'deadPushes', (select count(*) from public.partner_push_outbox where "deadAt" is not null),
    'overduePushes', (select count(*) from public.partner_push_outbox where "completedAt" is null and "deadAt" is null
      and "availableAt" < now() - interval '30 minutes'),
    'overdueKyc', (select count(*) from public.partner_kyc_cleanup where "queuedAt" < now() - interval '2 hours'),
    'payoutExceptions', (select count(*) from public.partner_payout_transfers where environment = 'production'
      and (status in ('FAILED','REVERSED') or (status in ('RESERVED','PENDING') and "createdAt" < now() - interval '1 hour')))
  );
$$;
revoke all on function public.partner_operations_health() from public, anon, authenticated;
grant execute on function public.partner_operations_health() to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160060' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160060', '202612160061');
end;
$$;
