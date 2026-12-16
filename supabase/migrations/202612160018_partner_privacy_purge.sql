alter table public.partner_closure_requests add column if not exists "purgedAt" timestamptz;
alter table public.partner_closure_requests add column if not exists "purgedBy" uuid references auth.users(id);

-- This removes partner-only sensitive data, not the shared customer/auth identity.
create or replace function public.partner_purge_closed_worker(p_admin uuid, p_worker text, p_confirm boolean)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if p_confirm is not true or not exists (
    select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN'
  ) then raise exception 'Super admin confirmation required'; end if;
  perform 1 from public.worker_profiles where id = p_worker for update;
  if not found then raise exception 'Worker not found'; end if;
  if not exists (select 1 from public.partner_closure_requests where "workerId" = p_worker
    and status = 'REVIEWED' and "purgedAt" is null for update) then raise exception 'Reviewed closure required'; end if;
  if exists (select 1 from public.jobs where "workerId" = p_worker and status::text in ('ACCEPTED', 'IN_PROGRESS'))
    or exists (select 1 from public.partner_job_earnings e where e."workerId" = p_worker and e."completedAt" is not null
      and not exists (select 1 from public.partner_settlements s where s."jobId" = e."jobId")) then
    raise exception 'Active jobs or unsettled earnings remain';
  end if;
  delete from public.worker_kyc_documents where "workerId" = p_worker;
  delete from public.worker_payout_accounts where "workerId" = p_worker;
  delete from public.worker_services where "workerId" = p_worker;
  delete from public.partner_device_tokens where "workerId" = p_worker;
  update public.worker_profiles set "isApproved" = false, "isOnline" = false,
    "approvalStatus" = 'NOT_SUBMITTED', "kycStatus" = 'NOT_STARTED', "payoutStatus" = 'NOT_ADDED',
    "primaryCategory" = null, city = null, area = null, availability = null, skills = '{}',
    "workPreferences" = '{}', "onlineUntil" = null, "onlineSessionEndsAt" = null
  where id = p_worker;
  update public.partner_closure_requests set "purgedAt" = now(), "purgedBy" = p_admin where "workerId" = p_worker;
  return true;
end;
$$;
revoke all on function public.partner_purge_closed_worker(uuid, text, boolean) from public, anon, authenticated;
grant execute on function public.partner_purge_closed_worker(uuid, text, boolean) to service_role;
