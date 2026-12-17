-- Read-only operator report. This does not verify external providers or live traffic.
create function public.partner_readiness_report()
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
    'schemaVersion', '202612160038',
    'requiredObjectsPresent', not exists (
      select 1 from unnest(array[
        'public.worker_profiles', 'public.worker_services', 'public.worker_kyc_documents',
        'public.worker_payout_accounts', 'public.partner_job_earnings', 'public.partner_settlements',
        'public.partner_payout_transfers', 'public.partner_inbox', 'public.partner_admins',
        'public.partner_push_outbox', 'public.partner_kyc_notice_acknowledgements'
      ]) as required(name) where to_regclass(required.name) is null
    ),
    'earningsPolicyConfigured', exists (select 1 from public.partner_earning_policy where singleton),
    'privateKycBucket', exists (select 1 from storage.buckets where id = 'worker-kyc' and public is false),
    'superAdminConfigured', exists (select 1 from public.partner_admins where role = 'SUPER_ADMIN'),
    'assignmentApprovalGuard', exists (select 1 from pg_trigger where tgrelid = 'public.jobs'::regclass
      and tgname = 'partner_job_approval_guard' and tgenabled in ('O', 'A'))
  );
$$;
revoke all on function public.partner_readiness_report() from public, anon, authenticated;
grant execute on function public.partner_readiness_report() to service_role;
