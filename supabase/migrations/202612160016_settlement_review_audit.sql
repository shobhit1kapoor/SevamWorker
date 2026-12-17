alter table public.partner_settlements add column if not exists "verifiedBy" uuid references auth.users(id);

create or replace function public.partner_admin_record_settlement(
  p_admin uuid, p_job text, p_provider text, p_reference text, p_amount numeric
) returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare v_id uuid;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  v_id := public.partner_record_settlement(p_job, p_provider, p_reference, p_amount);
  update public.partner_settlements set "verifiedBy" = coalesce("verifiedBy", p_admin) where id = v_id;
  return v_id;
end;
$$;
revoke all on function public.partner_admin_record_settlement(uuid, text, text, text, numeric) from public, anon, authenticated;
grant execute on function public.partner_admin_record_settlement(uuid, text, text, text, numeric) to service_role;

create or replace function public.partner_pending_settlements()
returns table ("jobId" text, "workerId" text, "workerAmount" numeric, "completedAt" timestamptz)
language sql security definer set search_path = public, pg_temp as $$
  select e."jobId", e."workerId", e."workerAmount", e."completedAt"
  from public.partner_job_earnings e
  where e."completedAt" is not null and not exists (
    select 1 from public.partner_settlements s where s."jobId" = e."jobId"
  ) order by e."completedAt" desc, e."jobId" limit 100;
$$;
revoke all on function public.partner_pending_settlements() from public, anon, authenticated;
grant execute on function public.partner_pending_settlements() to service_role;
