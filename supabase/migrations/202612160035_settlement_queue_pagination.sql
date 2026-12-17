create function public.partner_pending_settlements_page(p_offset integer)
returns table ("jobId" text, "workerId" text, "workerAmount" numeric, "completedAt" timestamptz)
language sql security definer set search_path = public, pg_temp as $$
  select e."jobId",e."workerId",e."workerAmount",e."completedAt"
  from public.partner_job_earnings e
  where p_offset between 0 and 10000000 and e."completedAt" is not null and (
    not exists (select 1 from public.partner_settlements s where s."jobId" = e."jobId")
    or exists (select 1 from public.partner_payout_transfers t where t."jobId" = e."jobId"
      and t.environment = 'production' and t.status = 'REVERSED')
  )
  order by e."completedAt" desc,e."jobId" limit 101 offset greatest(coalesce(p_offset,0),0);
$$;
revoke all on function public.partner_pending_settlements_page(integer) from public, anon, authenticated;
grant execute on function public.partner_pending_settlements_page(integer) to service_role;
