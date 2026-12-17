\set ON_ERROR_STOP on
-- Disposable fixture for the shared customer schema, not a production schema dump.
begin;
create role anon;
create role authenticated;
create role service_role;
create schema auth;
create table auth.users (id uuid primary key, phone text, phone_confirmed_at timestamptz);
create function auth.uid() returns uuid language sql stable as $$
  select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid
$$;
create schema storage;
create table storage.buckets (
  id text primary key, name text, public boolean, file_size_limit bigint, allowed_mime_types text[]
);
create schema extensions;
create extension pgcrypto with schema extensions;
set search_path = public, extensions, pg_temp;
create type public."UserType" as enum ('CUSTOMER', 'WORKER');
create table public.users (
  id text primary key, name text, phone text, "userType" public."UserType", "updatedAt" timestamp
);
create table public.worker_profiles (
  id text primary key, "userId" text references public.users(id),
  lat double precision, lng double precision,
  skills text[], "isOnline" boolean, "isApproved" boolean, rating numeric, "totalJobs" integer,
  "totalEarnings" numeric, "lastLocUpdateMs" bigint, "updatedAt" timestamp
);
create table public.service_categories (id text primary key);
create table public.services (id text primary key);
create type public."JobType" as enum ('PLUMBING', 'ELECTRICAL', 'PAINTING', 'CARPENTRY', 'CLEANING', 'AC_REPAIR', 'APPLIANCE_REPAIR', 'OTHER');
create type public."JobStatus" as enum ('PENDING', 'ACCEPTED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'DISPUTED');
create table public.jobs (
  id text primary key, "customerId" text references public.users(id), "workerId" text references public.worker_profiles(id),
  status public."JobStatus", type public."JobType", description text, address text, lat double precision, lng double precision, "scheduledAt" timestamp,
  "createdAt" timestamp, "acceptedAt" timestamp, "startedAt" timestamp, "completedAt" timestamp,
  "updatedAt" timestamp, "estimatedPrice" numeric, "finalPrice" numeric
);
create table public.booking_assignments (
  id text primary key,
  "jobId" text references public.jobs(id), "workerId" text references public.worker_profiles(id),
  "assignedAt" timestamp, "acceptedAt" timestamp, "startedAt" timestamp,
  "completedAt" timestamp, "updatedAt" timestamp
);
create table public.notifications (
  id text primary key, "userId" text not null references public.users(id), "jobId" text references public.jobs(id),
  title text not null, body text not null, "isRead" boolean not null default false, "createdAt" timestamp not null default now()
);
\ir ../migrations/202606080001_partner_backend.sql
\ir ../migrations/202606080002_partner_backend_retry.sql
\ir ../migrations/202612150000_shared_job_schedule.sql
\ir ../migrations/202612150001_partner_job_action_atomic.sql
\ir ../migrations/202612150002_partner_kyc_storage.sql
\ir ../migrations/202612150003_partner_kyc_upsert.sql
\ir ../migrations/202612150004_partner_earnings_summary.sql
\ir ../migrations/202612150005_secure_customer_job_otps.sql
\ir ../migrations/202612150006_partner_admin_review.sql
\ir ../migrations/202612150007_partner_dashboard_jobs.sql
\ir ../migrations/202612150008_partner_notification_preferences.sql
\ir ../migrations/202612150009_core_rls_hardening.sql
\ir ../migrations/202612150010_online_accept_guard.sql
\ir ../migrations/202612150011_partner_support_tickets.sql
\ir ../migrations/202612150012_atomic_partner_profile_save.sql
\ir ../migrations/202612150013_partner_push_tokens.sql
\ir ../migrations/202612150014_job_accept_eligibility.sql
\ir ../migrations/202612150015_require_selected_job_service.sql
\ir ../migrations/202612150016_partner_inbox.sql
\ir ../migrations/202612160001_lock_reviewed_kyc.sql
\ir ../migrations/202612160002_preserve_account_role.sql
\ir ../migrations/202612160003_atomic_partner_bootstrap.sql
\ir ../migrations/202612160004_partner_support_threads.sql
\ir ../migrations/202612160005_preserve_role_on_profile_save.sql
\ir ../migrations/202612160006_otp_extension_search_path.sql
-- Simulate an older deployed function with the unquoted field.
do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_admin_review_worker(uuid,text,text,text)'::regprocedure) into definition;
  execute replace(definition, 'v_worker."primaryCategory"', 'v_worker.primaryCategory');
end;
$$;
\ir ../migrations/202612160007_admin_category_identifier.sql
\ir ../migrations/202612160008_failed_otp_delivery.sql
\ir ../migrations/202612160009_lock_profile_during_review.sql
\ir ../migrations/202612160010_kyc_identity_type_binding.sql
\ir ../migrations/202612160011_partner_availability_lease.sql
\ir ../migrations/202612160012_partner_earnings_ledger.sql
\ir ../migrations/202612160013_partner_settlement_reconciliation.sql
\ir ../migrations/202612160014_partner_account_closure.sql
\ir ../migrations/202612160015_partner_closure_review.sql
\ir ../migrations/202612160016_settlement_review_audit.sql
\ir ../migrations/202612160017_kyc_retention_cleanup.sql
\ir ../migrations/202612160018_partner_privacy_purge.sql
\ir ../migrations/202612160019_partner_settlement_inbox.sql
\ir ../migrations/202612160020_partner_support_inbox.sql
\ir ../migrations/202612160021_partner_announcements.sql
\ir ../migrations/202612160022_partner_cashfree_payouts.sql
\ir ../migrations/202612160023_partner_price_integrity.sql
\ir ../migrations/202612160024_partner_material_change_review.sql
\ir ../migrations/202612160025_partner_push_outbox.sql
\ir ../migrations/202612160026_payout_lock_order.sql
\ir ../migrations/202612160027_normalize_review_services.sql
\ir ../migrations/202612160028_require_full_service_phrase.sql
\ir ../migrations/202612160029_service_phrase_boundaries.sql
\ir ../migrations/202612160030_kyc_upload_cleanup.sql
\ir ../migrations/202612160031_push_rejection_lookup.sql
\ir ../migrations/202612160032_rejected_job_accept_guard.sql
\ir ../migrations/202612160033_partner_bank_details.sql
\ir ../migrations/202612160034_cashfree_bank_transfers.sql
\ir ../migrations/202612160035_settlement_queue_pagination.sql
\ir ../migrations/202612160036_kyc_notice_acknowledgements.sql
\ir ../migrations/202612160037_strict_job_approval.sql
\ir ../migrations/202612160038_partner_readiness.sql
\ir ../migrations/202612160039_additional_partner_services.sql
\ir ../migrations/202612160040_multi_category_readiness.sql
\ir ../migrations/202612160041_unicode_location_matching.sql
\ir ../migrations/202612160042_shared_job_metadata.sql
\ir ../migrations/202612160043_identity_collision_guard.sql
\ir ../migrations/202612160044_enforce_account_suspension.sql
\ir ../migrations/202612160045_customer_job_types.sql
\ir ../migrations/202612160046_suspended_job_transitions.sql
\ir ../migrations/202612160047_accepted_price_integrity.sql
\ir ../migrations/202612160048_accept_quote.sql
\ir ../migrations/202612160049_unscheduled_job_counts.sql
\ir ../migrations/202612160050_partner_transition_guard.sql
\ir ../migrations/202612160051_release_unstarted_agreement.sql
\ir ../migrations/202612160052_requeue_push.sql
\ir ../migrations/202612160053_invalidate_released_otp.sql
\ir ../migrations/202612160054_partner_identity_links.sql
\ir ../migrations/202612160055_partner_service_rates.sql
\ir ../migrations/202612160056_partner_rate_audit.sql
\ir ../migrations/202612160057_partner_commission_admin.sql
\ir ../migrations/202612160058_worker_release.sql
\ir ../migrations/202612160059_release_status_guard.sql
\ir ../migrations/202612160060_release_customer_notification.sql
\ir ../migrations/202612160061_partner_operations_health.sql
\ir ../migrations/202612160062_retire_deleted_push_sources.sql
\ir ../migrations/202612160063_reconcile_attached_kyc_queue.sql
\ir ../migrations/202612160064_partner_job_location.sql
\ir ../migrations/202612160065_location_retention.sql

do $$
begin
  if has_function_privilege('authenticated', 'public.partner_set_service_rate(uuid,text,text,integer,text)', 'execute') then
    raise exception 'Client can change rates';
  end if;
  if has_function_privilege('authenticated', 'public.partner_set_commission(uuid,integer,text)', 'execute') then
    raise exception 'Client can change commission';
  end if;
  begin
    perform public.partner_set_commission('00000000-0000-0000-0000-000000000099', 8000, 'test approval');
    raise exception 'Unauthorized commission update succeeded';
  exception when raise_exception then if sqlerrm <> 'Super admin required' then raise; end if; end;
  begin
    perform public.partner_set_service_rate('00000000-0000-0000-0000-000000000099', 'PLUMBING', 'Tap repair', 500, 'test approval');
    raise exception 'Unauthorized rate update succeeded';
  exception when raise_exception then if sqlerrm <> 'Super admin required' then raise; end if; end;
end;
$$;

do $$
begin
  if has_function_privilege('authenticated', 'public.partner_service_quote(text,text)', 'execute') then
    raise exception 'Client can read private rate card';
  end if;
  if public.partner_service_quote('PLUMBING', 'Tap repair') is not null then raise exception 'Unconfigured rate quoted'; end if;
  insert into public.partner_service_rates(job_type, service_name, amount_inr) values ('PLUMBING', 'Tap repair', 500);
  if public.partner_service_quote('PLUMBING', 'Tap repair') <> 500 then raise exception 'Rate lookup failed'; end if;
  delete from public.partner_service_rates;
end;
$$;

do $$
begin
  insert into auth.users(id, phone, phone_confirmed_at) values
    ('00000000-0000-0000-0000-000000000091', '919876543210', now()),
    ('00000000-0000-0000-0000-000000000092', '919876543211', now()),
    ('00000000-0000-0000-0000-000000000093', '919876543210', null);
  insert into public.users(id, phone, "userType") values ('linked-customer', '+919876543210', 'CUSTOMER');
  if has_function_privilege('authenticated', 'public.partner_link_verified_identity(uuid,text,text)', 'execute') then
    raise exception 'Client can link identities';
  end if;
  begin
    perform public.partner_link_verified_identity('00000000-0000-0000-0000-000000000092', 'linked-customer', 'review-123');
    raise exception 'Mismatched phone linked';
  exception when raise_exception then if sqlerrm <> 'Identity cannot be linked' then raise; end if; end;
  begin
    perform public.partner_link_verified_identity('00000000-0000-0000-0000-000000000093', 'linked-customer', 'review-123');
    raise exception 'Unverified phone linked';
  exception when raise_exception then if sqlerrm <> 'Identity cannot be linked' then raise; end if; end;
  perform public.partner_link_verified_identity('00000000-0000-0000-0000-000000000091', 'linked-customer', 'review-123');
  perform public.partner_ensure_profile('00000000-0000-0000-0000-000000000091', '+919876543210');
  if not exists (select 1 from public.worker_profiles where "userId" = 'linked-customer') or
    exists (select 1 from public.users where id = '00000000-0000-0000-0000-000000000091') or
    not exists (select 1 from public.users where id = 'linked-customer' and "userType" = 'CUSTOMER') then
    raise exception 'Linked account was not preserved';
  end if;
  declare ticket uuid; begin
    insert into public.partner_support_tickets("workerId", category, subject, description)
      select id, 'GENERAL', 'Linked account', 'Help' from public.worker_profiles where "userId" = 'linked-customer'
      returning id into ticket;
    perform public.partner_support_reply('00000000-0000-0000-0000-000000000091', ticket, 'Reply');
    if not exists (select 1 from public.partner_support_messages where "ticketId" = ticket and sender = 'WORKER') then
      raise exception 'Linked support ownership failed';
    end if;
  end;
  update public.users set "bannedAt" = now() where id = 'linked-customer';
  begin
    perform public.partner_ensure_profile('00000000-0000-0000-0000-000000000091', '+919876543210');
    raise exception 'Suspended linked account accepted';
  exception when sqlstate 'P1002' then null; end;
end;
$$;

do $$
begin
  if has_function_privilege('service_role', 'public.partner_worker_job_action(text,text,text,text)', 'execute')
    or not has_function_privilege('service_role', 'public.partner_accept_quoted_job(text,text,numeric,integer)', 'execute')
    or has_function_privilege('authenticated', 'public.partner_accept_quoted_job(text,text,numeric,integer)', 'execute') then
    raise exception 'Quoted acceptance permissions are incorrect';
  end if;
  begin
    perform public.partner_nonaccept_job_action('worker', 'job', 'ACCEPT', '');
    raise exception 'Unquoted acceptance was allowed';
  exception when raise_exception then if sqlerrm <> 'Job quote changed' then raise; end if; end;
end;
$$;

do $$
begin
  insert into public.users (id, phone, "userType") values ('legacy-customer', '+919876543210', 'CUSTOMER');
  begin
    perform public.partner_ensure_profile('new-auth-id', '+919876543210');
    raise exception 'Expected account linking conflict';
  exception when sqlstate 'P1001' then
    null;
  end;
  if exists (select 1 from public.users where id = 'new-auth-id')
    or exists (select 1 from public.worker_profiles where "userId" = 'new-auth-id') then
    raise exception 'Conflicting identity was created';
  end if;
  update public.users set "bannedAt" = now() where id = 'legacy-customer';
  begin
    perform public.partner_ensure_profile('legacy-customer', '+919876543210');
    raise exception 'Expected suspended account rejection';
  exception when sqlstate 'P1002' then null;
  end;
  update public.users set "bannedAt" = null where id = 'legacy-customer';
end;
$$;
do $$
begin
  insert into public.jobs (id, status, type) values ('metadata-legacy', 'PENDING', 'PLUMBING');
  begin
    update public.jobs set "serviceName" = 'Tap repair' where id = 'metadata-legacy';
    raise exception 'Partial metadata accepted';
  exception when others then
    if sqlerrm <> 'Service name, city and area must be supplied together' then raise; end if;
  end;
  update public.jobs set "serviceName" = 'Tap repair', city = 'Delhi', area = 'Karol Bagh' where id = 'metadata-legacy';
  delete from public.jobs where id = 'metadata-legacy';
  if public.partner_normalize_location('करोल बाग') <> public.partner_normalize_location('करोल-बाग')
    or public.partner_normalize_location('दिल्ली') = public.partner_normalize_location('मुंबई')
    or public.partner_normalize_location('!!!') <> '' then
    raise exception 'Unicode location normalization failed';
  end if;
  if (public.partner_readiness_report()->>'requiredObjectsPresent')::boolean is not true
    or public.partner_readiness_report()->>'schemaVersion' <> '202612160065'
    or (public.partner_readiness_report()->>'suspendedJobGuard')::boolean is not true
    or (public.partner_readiness_report()->>'customerJobTypes')::boolean is not true
    or (public.partner_readiness_report()->>'jobMetadataContract')::boolean is not true
    or (public.partner_readiness_report()->>'unicodeLocationGuard')::boolean is not true
    or (public.partner_readiness_report()->>'multiCategoryCoverage')::boolean is not true
    or (public.partner_readiness_report()->>'privateKycBucket')::boolean is not true
    or (public.partner_readiness_report()->>'assignmentApprovalGuard')::boolean is not true
    or (public.partner_readiness_report()->>'earningsPolicyConfigured')::boolean is not false then
    raise exception 'Unexpected initial readiness report';
  end if;
  if has_function_privilege('anon', 'public.partner_readiness_report()', 'EXECUTE')
    or has_function_privilege('authenticated', 'public.partner_readiness_report()', 'EXECUTE')
    or not has_function_privilege('service_role', 'public.partner_readiness_report()', 'EXECUTE') then
    raise exception 'Readiness report privileges are not restricted';
  end if;
  if public.partner_service_phrase_matches('Non-vegetarian', 'Vegetarian')
    or not public.partner_service_phrase_matches('South Indian non-vegetarian', 'Non-vegetarian')
    or not public.partner_service_phrase_matches('Bathroom Tap Repair', 'Tap repair') then
    raise exception 'Service phrase matching failed';
  end if;
  if not exists (select 1 from storage.buckets where id = 'worker-kyc' and not public) then
    raise exception 'Private KYC bucket missing';
  end if;
  if not exists (select 1 from pg_trigger where tgname = 'partner_job_accept_eligibility_guard') then
    raise exception 'Job eligibility trigger missing';
  end if;
end;
$$;

-- Exercise the composed functions and triggers, not just DDL creation.
do $$
declare
  worker text;
  other_worker text;
  result jsonb;
  ticket_id uuid;
begin
  insert into auth.users(id) values ('00000000-0000-0000-0000-000000000003');
  insert into public.partner_admins ("userId") values ('00000000-0000-0000-0000-000000000003');
  insert into public.users (id, name, "userType") values ('customer', 'Customer', 'CUSTOMER');
  result := public.partner_ensure_profile('00000000-0000-0000-0000-000000000001', '+919000000001');
  worker := result->'worker'->>'id';
  result := public.partner_ensure_profile('00000000-0000-0000-0000-000000000002', '+919000000002');
  other_worker := result->'worker'->>'id';
  update public.partner_admins set role = 'SUPER_ADMIN' where "userId" = '00000000-0000-0000-0000-000000000003';
  perform public.partner_set_commission('00000000-0000-0000-0000-000000000003', 8000, 'test approval');
  perform public.partner_set_commission('00000000-0000-0000-0000-000000000003', 7500, 'test revision');
  if not exists (select 1 from public.partner_commission_audit where old_basis_points = 8000 and new_basis_points = 7500) then
    raise exception 'Commission audit failed';
  end if;
  -- Restore the unconfigured state for the acceptance guard test below.
  delete from public.partner_earning_policy where singleton;
  perform public.partner_set_service_rate('00000000-0000-0000-0000-000000000003', 'PLUMBING', 'Tap repair', 500, 'test approval');
  perform public.partner_set_service_rate('00000000-0000-0000-0000-000000000003', 'PLUMBING', 'Tap repair', 600, 'test revision');
  if public.partner_service_quote('PLUMBING', 'Tap repair') <> 600 or not exists (
    select 1 from public.partner_rate_audit where old_amount = 500 and new_amount = 600
  ) then raise exception 'Rate audit failed'; end if;
  begin
    perform public.partner_set_service_rate('00000000-0000-0000-0000-000000000003', 'PLUMBING', 'Unknown', 500, 'test approval');
    raise exception 'Unknown service accepted';
  exception when raise_exception then if sqlerrm <> 'Invalid rate' then raise; end if; end;
  perform public.partner_update_profile_atomic(
    other_worker, '00000000-0000-0000-0000-000000000002', 'Bank Worker', '+919000000002',
    array['PLUMBING'], 'PAYOUT', false, 'Plumber', 'Gurugram', 'Sector 45',
    'Daytime', '{"selectedSkills":["Tap repair"]}', 'NOT_STARTED', 'NOT_SUBMITTED', 'ADDED', '{}',
    null, now()::timestamp, false, null, null, false, '',
    '{"ciphertext":"encrypted-fixture","last4":"9012","ifsc":"HDFC0001234","holder":"Bank Worker","name":"Example Bank"}'
  );
  declare
    ref uuid;
  begin
    select "bankReference" into ref from public.worker_payout_accounts where "workerId" = other_worker and type = 'BANK';
    if ref is null then raise exception 'Bank destination not saved'; end if;
    perform public.partner_verify_bank_payout('00000000-0000-0000-0000-000000000003', other_worker, ref);
    if not exists (select 1 from public.worker_payout_accounts where "workerId" = other_worker and "isVerified") then
      raise exception 'Bank verification failed';
    end if;
    perform public.partner_update_profile_atomic(
      other_worker, '00000000-0000-0000-0000-000000000002', 'Bank Worker', '+919000000002',
      array['PLUMBING'], 'PAYOUT', false, 'Plumber', 'Gurugram', 'Sector 45',
      'Daytime', '{"selectedSkills":["Tap repair"]}', 'NOT_STARTED', 'NOT_SUBMITTED', 'ADDED', '{}',
      null, now()::timestamp, false, null, null, false, '',
      '{"ciphertext":"new-encrypted-fixture","last4":"3456","ifsc":"HDFC0001234","holder":"Bank Worker","name":"Example Bank"}'
    );
    if exists (select 1 from public.worker_payout_accounts where "workerId" = other_worker and "isVerified") then
      raise exception 'Changed bank destination retained verification';
    end if;
    begin
      perform public.partner_verify_bank_payout('00000000-0000-0000-0000-000000000003', other_worker, ref);
      raise exception 'Stale bank reference accepted';
    exception when others then if sqlerrm <> 'Destination changed' then raise; end if; end;
  end;
  perform public.partner_update_profile_atomic(
    worker, '00000000-0000-0000-0000-000000000001', 'Ramesh', '+919000000001',
    array['PLUMBING'], 'PAYOUT', false, 'Plumber', 'Gurugram', 'Sector 45',
    'Daytime', '{"selectedSkills":["Tap repair"],"serviceArea":"Sector 45"}',
    'NOT_STARTED', 'NOT_SUBMITTED', 'ADDED', '{}', null, now()::timestamp,
    true, 'Aadhaar', now()::timestamp, true, 'ramesh@bank'
  );
  -- Fixture object paths stand in for private storage uploads.
  perform public.partner_save_kyc(worker, null, null, 'id', 'private/id', null);
  perform public.partner_save_kyc(worker, null, null, 'selfie', 'private/selfie', null);
  perform public.partner_save_kyc(worker, null, null, 'address', 'private/address', null);
  update public.worker_kyc_documents set "selfieUrl" = worker || '/selfie/old' where "workerId" = worker;
  update public.worker_kyc_documents set "selfieUrl" = worker || '/selfie/new' where "workerId" = worker;
  if exists (select 1 from public.partner_kyc_cleanup_candidates() path where path = worker || '/selfie/old') then
    raise exception 'Fresh cleanup entry was not deferred';
  end if;
  update public.partner_kyc_cleanup set "queuedAt" = now() - interval '2 hours' where path = worker || '/selfie/old';
  insert into public.partner_kyc_cleanup(path, "queuedAt") values (worker || '/selfie/new', now() - interval '2 hours');
  if not exists (select 1 from public.partner_kyc_cleanup where path = worker || '/selfie/old')
    or not exists (select 1 from public.partner_kyc_cleanup_candidates() path where path = worker || '/selfie/old')
    or exists (select 1 from public.partner_kyc_cleanup_candidates() path where path = worker || '/selfie/new') then
    raise exception 'KYC cleanup did not preserve current document';
  end if;
  perform public.partner_clear_attached_kyc_queue();
  if exists (select 1 from public.partner_kyc_cleanup where path = worker || '/selfie/new')
    or not exists (select 1 from public.partner_kyc_cleanup where path = worker || '/selfie/old')
    or not exists (select 1 from public.worker_kyc_documents where "workerId" = worker and "selfieUrl" = worker || '/selfie/new') then
    raise exception 'Attached queue reconciliation removed the wrong data';
  end if;
  perform public.partner_update_profile_atomic(
    worker, '00000000-0000-0000-0000-000000000001', 'Ramesh', '+919000000001',
    array['PLUMBING'], 'ADMIN_REVIEW', false, 'Plumber', 'Gurugram', 'Sector 45',
    'Daytime', '{"selectedSkills":["Tap repair"],"serviceArea":"Sector 45"}',
    'UNDER_REVIEW', 'UNDER_REVIEW', 'ADDED', '{}', now()::timestamp, now()::timestamp,
    true, 'Aadhaar', now()::timestamp, true, 'ramesh@bank'
  );
  begin
    perform public.partner_update_profile_atomic(
      worker, '00000000-0000-0000-0000-000000000001', 'Changed', '+919000000001',
      array['PLUMBING'], 'ADMIN_REVIEW', false, 'Plumber', 'Gurugram', 'Sector 45',
      'Daytime', '{"selectedSkills":["Tap repair"]}', 'UNDER_REVIEW', 'UNDER_REVIEW',
      'ADDED', '{}', now()::timestamp, now()::timestamp, false, null, null, true, 'changed@bank'
    );
    raise exception 'Review-sensitive update unexpectedly succeeded';
  exception when others then
    if sqlerrm <> 'Profile is locked during admin review' then raise; end if;
  end;
  if (select name from public.users where id = '00000000-0000-0000-0000-000000000001') <> 'Ramesh' then
    raise exception 'Review-sensitive update changed the user';
  end if;
  perform public.partner_admin_review_worker('00000000-0000-0000-0000-000000000003', worker, 'APPROVED', null);
  update public.worker_profiles set "workPreferences" = '{"selectedSkills":["Tap repair","Pipe repair"],"serviceArea":"Sector 45"}' where id = worker;
  perform public.partner_admin_review_worker('00000000-0000-0000-0000-000000000003', worker, 'APPROVED', null);
  update public.worker_profiles set "workPreferences" = '{"selectedSkills":["Pipe repair","Tap repair","Tap repair"],"serviceArea":"Sector 45"}' where id = worker;
  if not exists (select 1 from public.worker_profiles where id = worker and "approvalStatus" = 'APPROVED') then
    raise exception 'Reordered service selections revoked approval';
  end if;
  perform public.partner_update_profile_atomic(
    worker, '00000000-0000-0000-0000-000000000001', 'Ramesh', '+919000000001',
    array['PLUMBING'], 'APPROVED', null, 'Plumber', 'Gurugram', 'Sector 45',
    'Daytime', '{"selectedSkills":["Tap repair","Pipe repair"],"serviceArea":"Sector 45","additionalServices":{"Electrician":["Wiring"]}}',
    'VERIFIED', 'APPROVED', 'ADDED', '{}', null, now()::timestamp,
    false, 'Aadhaar', null, false, ''
  );
  if not exists (select 1 from public.worker_profiles where id = worker and "approvalStatus" = 'UNDER_REVIEW' and not "isApproved") then
    raise exception 'Additional coverage retained approval';
  end if;
  if not exists (select 1 from public.worker_services where "workerId" = worker
    and "categoryName" = 'Electrician' and "skillName" = 'Wiring' and "isActive") then
    raise exception 'Additional service not saved';
  end if;
  perform public.partner_admin_review_worker('00000000-0000-0000-0000-000000000003', worker, 'APPROVED', null);
  update public.worker_profiles set "isOnline" = true, "onlineUntil" = now() - interval '1 second' where id = worker;
  perform public.partner_update_profile_atomic(
    worker, '00000000-0000-0000-0000-000000000001', 'Ramesh', '+919000000001',
    array['PLUMBING'], 'APPROVED', null, 'Plumber', 'Gurugram', 'Sector 45',
    'Daytime', '{"selectedSkills":["Pipe repair","Tap repair"],"serviceArea":"Sector 45","additionalServices":{"Electrician":["Wiring"]}}',
    'VERIFIED', 'APPROVED', 'ADDED', '{}', null, now()::timestamp,
    false, 'Aadhaar', null, false, ''
  );
  if not (select "isOnline" from public.worker_profiles where id = worker) then
    raise exception 'Profile save changed availability';
  end if;
  update public.worker_profiles set area = 'Sector 46' where id = worker;
  if not exists (select 1 from public.worker_profiles where id = worker and "approvalStatus" = 'UNDER_REVIEW'
    and not "isApproved" and not "isOnline" and "onlineUntil" is null) then
    raise exception 'Material coverage change retained approval';
  end if;
  update public.worker_profiles set area = 'Sector 45' where id = worker;
  perform public.partner_admin_review_worker('00000000-0000-0000-0000-000000000003', worker, 'APPROVED', null);
  update public.worker_profiles set "isOnline" = true where id = worker;
  insert into public.jobs (id, "customerId", status, type, "serviceName", city, area, "estimatedPrice", "scheduledAt")
  values ('job', 'customer', 'PENDING', 'PLUMBING', 'Tap repair', 'Gurugram', 'Sector 45', 500, now());
  if not exists (select 1 from public.partner_push_outbox where "eventTable" = 'jobs' and "recordId" = 'job') then
    raise exception 'Job push was not queued';
  end if;
  begin
    update public.jobs set status = 'ACCEPTED', "workerId" = worker where id = 'job';
    raise exception 'Expired availability allowed acceptance';
  exception when others then
    if sqlerrm <> 'Partner job requires quoted acceptance' then raise; end if;
  end;
  update public.worker_profiles set "onlineUntil" = now() + interval '1 hour' where id = worker;
  begin
    perform public.partner_accept_quoted_job(worker, 'job', 500, 8000);
    raise exception 'Unconfigured earnings policy allowed acceptance';
  exception when others then
    if sqlerrm <> 'Partner earnings policy is not configured' then raise; end if;
  end;
  insert into public.partner_earning_policy (singleton, worker_basis_points) values (true, 8000);
  insert into public.jobs (id, "customerId", status, type, "serviceName", city, area, "estimatedPrice")
  values ('invalid-price-job', 'customer', 'PENDING', 'PLUMBING', 'Tap repair', 'Gurugram', 'Sector 45', 0);
  begin
    perform public.partner_accept_quoted_job(worker, 'invalid-price-job', 0, 8000);
    raise exception 'Zero-price job accepted';
  exception when raise_exception then if sqlerrm <> 'A valid unchanged job price is required for acceptance' then raise; end if; end;
  delete from public.jobs where id = 'invalid-price-job';
  begin
    insert into public.jobs (id, "customerId", status, type, "serviceName", city, area, "estimatedPrice")
    values ('secondary-job', 'customer', 'PENDING', 'ELECTRICAL', 'Wiring', 'Gurugram', 'Sector 45', 500);
    perform public.partner_accept_quoted_job(worker, 'secondary-job', 500, 8000);
    if not exists (select 1 from public.partner_job_earnings where "jobId" = 'secondary-job') then
      raise exception 'Secondary service assignment failed';
    end if;
    perform public.partner_release_job(worker, 'secondary-job', 'TRAVEL_ISSUE');
    if not exists (select 1 from public.jobs where id = 'secondary-job' and status = 'PENDING' and "workerId" is null)
      or not exists (select 1 from public.partner_worker_releases where "jobId" = 'secondary-job' and reason = 'TRAVEL_ISSUE')
      or not exists (select 1 from public.notifications where "jobId" = 'secondary-job' and "userId" = 'customer' and title = 'Finding a new partner')
      or not exists (select 1 from public.partner_agreement_releases where "jobId" = 'secondary-job' and reason = 'REASSIGNED') then
      raise exception 'Release did not preserve and requeue agreement';
    end if;
    begin
      perform public.partner_accept_quoted_job(worker, 'secondary-job', 500, 8000);
      raise exception 'Released job was reclaimed';
    exception when raise_exception then if sqlerrm <> 'Worker already rejected this job' then raise; end if; end;
    raise exception 'rollback secondary fixture';
  exception when raise_exception then if sqlerrm <> 'rollback secondary fixture' then raise; end if; end;
  insert into public.jobs (id, "customerId", status, type, "serviceName", city, area, "estimatedPrice", "scheduledAt")
  values ('rejected-job', 'customer', 'PENDING', 'PLUMBING', 'Tap repair', 'Gurugram', 'Sector 45', 500, now());
  perform public.partner_worker_job_action(worker, 'rejected-job', 'REJECT');
  begin
    perform public.partner_accept_quoted_job(worker, 'rejected-job', 500, 8000);
    raise exception 'Rejected job was accepted';
  exception when raise_exception then if sqlerrm <> 'Worker already rejected this job' then raise; end if; end;
  begin
    perform public.partner_accept_quoted_job(worker, 'job', 501, 8000);
    raise exception 'Stale price accepted';
  exception when raise_exception then if sqlerrm <> 'Job quote changed' then raise; end if; end;
  begin
    perform public.partner_accept_quoted_job(worker, 'job', 500, 7000);
    raise exception 'Stale commission accepted';
  exception when raise_exception then if sqlerrm <> 'Job quote changed' then raise; end if; end;
  result := public.partner_accept_quoted_job(worker, 'job', 500, 8000);
  if result->>'status' <> 'ACCEPTED' then raise exception 'Accept failed'; end if;
  begin
    update public.jobs set status = 'IN_PROGRESS' where id = 'job';
    raise exception 'Direct start bypassed OTP';
  exception when raise_exception then if sqlerrm <> 'Partner job requires customer OTP verification' then raise; end if; end;
  update public.jobs set "scheduledAt" = null, "createdAt" = now() at time zone 'UTC' where id = 'job';
  if (public.partner_worker_earnings(worker)->>'todayJobs')::integer <> 1 then
    raise exception 'Unscheduled booking missing from today count';
  end if;
  begin
    update public.jobs set "finalPrice" = 900 where id = 'job';
    raise exception 'Accepted price changed without reconciliation';
  exception when raise_exception then if sqlerrm <> 'Booked partner earnings require financial reconciliation' then raise; end if; end;
  update public.jobs set "finalPrice" = 500 where id = 'job';
  begin
    update public.worker_profiles set area = 'Sector 46' where id = worker;
    raise exception 'Coverage changed during active job';
  exception when raise_exception then if sqlerrm <> 'Complete active jobs before changing service coverage' then raise; end if; end;
  begin
    perform public.partner_request_closure(worker);
    raise exception 'Closure allowed with active job';
  exception when others then
    if sqlerrm <> 'Complete active jobs before requesting closure' then raise; end if;
  end;
  update public.partner_earning_policy set worker_basis_points = 6500;
  begin
    insert into public.jobs (id, "customerId", status, type, "serviceName", city, area, "estimatedPrice")
      values ('release-job', 'customer', 'PENDING', 'PLUMBING', 'Tap repair', 'Gurugram', 'Sector 45', 500);
    perform public.partner_accept_quoted_job(worker, 'release-job', 500, 6500);
    insert into public.worker_job_otp_secrets ("jobId","startOtpHash","startRequestCount")
      values ('release-job', 'test-hash', 2);
    update public.partner_push_outbox set "completedAt" = now(), attempts = 1 where "eventTable" = 'jobs' and "recordId" = 'release-job';
    update public.jobs set status = 'PENDING', "workerId" = null where id = 'release-job';
    if exists (select 1 from public.partner_job_earnings where "jobId" = 'release-job')
      or not exists (select 1 from public.partner_agreement_releases where "jobId" = 'release-job' and reason = 'REASSIGNED')
      or exists (select 1 from public.booking_assignments where "jobId" = 'release-job') then
      raise exception 'Release was not archived correctly';
    end if;
    if not exists (select 1 from public.partner_push_outbox where "eventTable" = 'jobs' and "recordId" = 'release-job'
      and "completedAt" is null and attempts = 0) then raise exception 'Requeued push was not rearmed'; end if;
    if not exists (select 1 from public.worker_job_otp_secrets where "jobId" = 'release-job'
      and "startOtpHash" is null and "startRequestCount" = 2) then raise exception 'Released OTP was not invalidated'; end if;
    raise exception 'rollback release fixture';
  exception when raise_exception then if sqlerrm <> 'rollback release fixture' then raise; end if; end;
  begin
    insert into public.jobs (id, "customerId", status, type, "serviceName", city, area, "estimatedPrice")
      values ('cancel-job', 'customer', 'PENDING', 'PLUMBING', 'Tap repair', 'Gurugram', 'Sector 45', 500);
    perform public.partner_accept_quoted_job(worker, 'cancel-job', 500, 6500);
    update public.jobs set status = 'CANCELLED' where id = 'cancel-job';
    if exists (select 1 from public.partner_job_earnings where "jobId" = 'cancel-job')
      or not exists (select 1 from public.partner_agreement_releases where "jobId" = 'cancel-job' and reason = 'CANCELLED') then
      raise exception 'Cancellation was not archived correctly';
    end if;
    raise exception 'rollback cancellation fixture';
  exception when raise_exception then if sqlerrm <> 'rollback cancellation fixture' then raise; end if; end;
  perform public.partner_nonaccept_job_action(worker, 'job', 'ON_THE_WAY', '');
  perform public.partner_nonaccept_job_action(worker, 'job', 'ARRIVED', '');
  perform public.partner_issue_customer_job_otp('customer', 'job', 'START', '123456');
  result := public.partner_nonaccept_job_action(worker, 'job', 'START', '000000');
  if result->>'error' is null then raise exception 'Invalid OTP accepted'; end if;
  result := public.partner_nonaccept_job_action(worker, 'job', 'START', '123456');
  if result->>'status' <> 'STARTED' then raise exception 'Start failed'; end if;
  begin
    update public.jobs set status = 'COMPLETED' where id = 'job';
    raise exception 'Direct completion bypassed OTP';
  exception when raise_exception then if sqlerrm <> 'Partner job requires customer OTP verification' then raise; end if; end;
  perform public.partner_issue_customer_job_otp('customer', 'job', 'COMPLETION', '654321');
  result := public.partner_nonaccept_job_action(worker, 'job', 'COMPLETE', '654321');
  if result->>'status' <> 'COMPLETED' then raise exception 'Completion failed'; end if;
  if (public.partner_worker_earnings(worker)->>'totalEarnings')::numeric <> 400 then
    raise exception 'Earnings not reflected';
  end if;
  if (select "basisPoints" from public.partner_job_earnings where "jobId" = 'job') <> 8000 then
    raise exception 'Accepted job rate changed';
  end if;
  begin
    update public.jobs set "finalPrice" = 900 where id = 'job';
    raise exception 'Booked price changed without reconciliation';
  exception when raise_exception then if sqlerrm <> 'Booked partner earnings require financial reconciliation' then raise; end if; end;
  begin
    update public.jobs set "workerId" = null where id = 'job';
    raise exception 'Booked worker removed without reconciliation';
  exception when raise_exception then if sqlerrm <> 'Booked partner earnings require financial reconciliation' then raise; end if; end;
  insert into public.jobs (id, "customerId", "workerId", status) values ('no-price', 'customer', worker, 'IN_PROGRESS');
  begin
    update public.jobs set status = 'COMPLETED', "finalPrice" = 0 where id = 'no-price';
    raise exception 'Zero price accepted';
  exception when raise_exception then if sqlerrm <> 'A positive job price is required before completion' then raise; end if; end;
  delete from public.jobs where id = 'no-price';
  update public.partner_admins set role = 'SUPER_ADMIN' where "userId" = '00000000-0000-0000-0000-000000000003';
  insert into public.jobs (id, "customerId", "workerId", status) values ('payout-job', 'customer', worker, 'COMPLETED');
  insert into public.partner_job_earnings ("jobId", "workerId", "basisPoints", "workerAmount", "completedAt")
    values ('payout-job', worker, 8000, 200, now());
  insert into public.jobs (id, "customerId", "workerId", status)
    select 'queue-' || n, 'customer', worker, 'COMPLETED' from generate_series(1, 101) n;
  insert into public.partner_job_earnings ("jobId","workerId","basisPoints","workerAmount","completedAt")
    select 'queue-' || n, worker, 8000, 200, now() + interval '1 day' from generate_series(1, 101) n;
  if (select count(*) from public.partner_pending_settlements_page(0)) <> 101 or
    not exists (select 1 from public.partner_pending_settlements_page(100) where "jobId" like 'queue-%') or
    exists (select 1 from (select "jobId" from public.partner_pending_settlements_page(0) limit 100) a
      join public.partner_pending_settlements_page(100) b using ("jobId")) then
    raise exception 'Settlement pagination failed';
  end if;
  delete from public.partner_job_earnings where "jobId" like 'queue-%';
  delete from public.jobs where id like 'queue-%';
  begin
    perform public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000003', 'payout-job', 'sandbox', true);
    raise exception 'Unverified destination accepted';
  exception when raise_exception then if sqlerrm <> 'Verified destination unavailable' then raise; end if; end;
  perform public.partner_verify_payout('00000000-0000-0000-0000-000000000003', worker, 'ramesh@bank');
  update public.worker_payout_accounts set "upiId" = 'other@bank' where "workerId" = worker;
  if exists (select 1 from public.worker_payout_accounts where "workerId" = worker and "isVerified") then
    raise exception 'Changed destination remained verified';
  end if;
  update public.worker_payout_accounts set "upiId" = 'ramesh@bank' where "workerId" = worker;
  perform public.partner_verify_payout('00000000-0000-0000-0000-000000000003', worker, 'ramesh@bank');
  result := public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000003', 'payout-job', 'sandbox', true);
  if result->>'created' <> 'true' then raise exception 'Reservation failed'; end if;
  if (public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000003', 'payout-job', 'sandbox', true)->>'created') <> 'false' then
    raise exception 'Duplicate reservation';
  end if;
  begin
    perform public.partner_apply_cashfree_status(result->>'transferId', 'SUCCESS', 201, result->>'vpa');
    raise exception 'Mismatched amount accepted';
  exception when raise_exception then if sqlerrm <> 'Transfer mismatch' then raise; end if; end;
  perform public.partner_apply_cashfree_status(result->>'transferId', 'SUCCESS', 200, result->>'vpa');
  if exists (select 1 from public.partner_settlements where "jobId" = 'payout-job') then raise exception 'Sandbox booked real settlement'; end if;
  result := public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000003', 'payout-job', 'production', true);
  begin
    perform public.partner_record_settlement('payout-job', 'manual', 'ref2', 200);
    raise exception 'Manual settlement bypassed reservation';
  exception when raise_exception then if sqlerrm <> 'Provider transfer exists; reconcile through provider' then raise; end if; end;
  perform public.partner_apply_cashfree_status(result->>'transferId', 'SUCCESS', 200, result->>'vpa');
  if not exists (select 1 from public.partner_settlements where "jobId" = 'payout-job') then raise exception 'Production settlement missing'; end if;
  insert into public.jobs (id, "customerId", "workerId", status) values ('bank-payout-job', 'customer', worker, 'COMPLETED');
  insert into public.partner_job_earnings ("jobId","workerId","basisPoints","workerAmount","completedAt")
    values ('bank-payout-job', worker, 8000, 200, now());
  update public.worker_payout_accounts set type = 'BANK', "upiId" = null, "bankCiphertext" = 'encrypted-snapshot',
    "bankReference" = gen_random_uuid(), ifsc = 'HDFC0001234', "accountHolderName" = 'Ramesh Kumar' where "workerId" = worker;
  perform public.partner_verify_bank_payout('00000000-0000-0000-0000-000000000003', worker,
    (select "bankReference" from public.worker_payout_accounts where "workerId" = worker));
  result := public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000003', 'bank-payout-job', 'sandbox', true);
  if result->>'destinationType' <> 'BANK' or result->>'bankCiphertext' <> 'encrypted-snapshot'
    or result->>'bankIfsc' <> 'HDFC0001234' then raise exception 'Bank snapshot missing'; end if;
  update public.worker_payout_accounts set "bankReference" = gen_random_uuid(), "bankCiphertext" = 'changed' where "workerId" = worker;
  if (public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000003', 'bank-payout-job', 'sandbox', true)->>'bankCiphertext') <> 'encrypted-snapshot' then
    raise exception 'Bank reservation changed on retry';
  end if;
  perform public.partner_apply_cashfree_status(result->>'transferId', 'SUCCESS', 200, result->>'vpa');
  delete from public.partner_payout_transfers where "jobId" = 'bank-payout-job';
  delete from public.partner_job_earnings where "jobId" = 'bank-payout-job';
  delete from public.jobs where id = 'bank-payout-job';
  update public.worker_payout_accounts set type = 'UPI', "upiId" = 'ramesh@bank' where "workerId" = worker;
  perform public.partner_verify_payout('00000000-0000-0000-0000-000000000003', worker, 'ramesh@bank');
  -- Remove the isolated sandbox fixture before the later closure test.
  delete from public.partner_payout_transfers where "jobId" = 'payout-job';
  delete from public.partner_settlements where "jobId" = 'payout-job';
  delete from public.partner_job_earnings where "jobId" = 'payout-job';
  delete from public.jobs where id = 'payout-job';
  begin
    perform public.partner_record_settlement('job', 'test', 'ref', 399);
    raise exception 'Incorrect settlement amount accepted';
  exception when others then
    if sqlerrm <> 'Invalid settlement details' then raise; end if;
  end;
  if public.partner_record_settlement('job', 'test', 'ref', 400) is distinct from
    public.partner_record_settlement('job', 'test', 'ref', 400) then
    raise exception 'Settlement is not idempotent';
  end if;
  begin
    perform public.partner_record_settlement('job', 'test', 'other-ref', 400);
    raise exception 'Duplicate settlement accepted';
  exception when others then
    if sqlerrm <> 'Job already settled' then raise; end if;
  end;
  if public.partner_request_closure(worker) <> 'REQUESTED' then raise exception 'Closure request failed'; end if;
  begin
    update public.worker_profiles set "isOnline" = true where id = worker;
    raise exception 'Closed worker went online';
  exception when others then
    if sqlerrm <> 'Account closure is pending' then raise; end if;
  end;
  if not public.partner_cancel_closure(worker) then raise exception 'Closure cancellation failed'; end if;
  perform public.partner_request_closure(worker);
  begin
    perform public.partner_review_closure('00000000-0000-0000-0000-000000000001', worker, 'Reviewed retention requirements');
    raise exception 'Non-admin reviewed closure';
  exception when others then
    if sqlerrm <> 'Super admin required' then raise; end if;
  end;
  insert into public.partner_admins ("userId", role)
  values ('00000000-0000-0000-0000-000000000003', 'SUPER_ADMIN')
  on conflict ("userId") do update set role = 'SUPER_ADMIN';
  if exists (select 1 from public.partner_pending_settlements() where "jobId" = 'job') then
    raise exception 'Paid job appears in settlement queue';
  end if;
  perform public.partner_admin_record_settlement('00000000-0000-0000-0000-000000000003', 'job', 'test', 'ref', 400);
  if not exists (select 1 from public.partner_settlements where "jobId" = 'job'
    and "verifiedBy" = '00000000-0000-0000-0000-000000000003') then
    raise exception 'Settlement reviewer missing';
  end if;
  perform public.partner_review_closure('00000000-0000-0000-0000-000000000003', worker, 'Retention review completed');
  if not exists (select 1 from public.partner_closure_reviews where "workerId" = worker) then
    raise exception 'Closure review audit missing';
  end if;
  begin
    perform public.partner_purge_closed_worker('00000000-0000-0000-0000-000000000003', worker, false);
    raise exception 'Unconfirmed purge accepted';
  exception when others then
    if sqlerrm <> 'Super admin confirmation required' then raise; end if;
  end;
  perform public.partner_purge_closed_worker('00000000-0000-0000-0000-000000000003', worker, true);
  if exists (select 1 from public.worker_kyc_documents where "workerId" = worker)
    or exists (select 1 from public.worker_payout_accounts where "workerId" = worker)
    or exists (select 1 from public.partner_payout_verifications where "workerId" = worker)
    or not exists (select 1 from public.users where id = '00000000-0000-0000-0000-000000000001')
    or not exists (select 1 from public.partner_settlements where "jobId" = 'job') then
    raise exception 'Purge failed to preserve identity or financial records';
  end if;
  if not exists (select 1 from public.partner_inbox where "workerId" = worker and "eventKey" = 'completed:job') then
    raise exception 'Completion inbox event missing';
  end if;
  if (select count(*) from public.partner_inbox where "workerId" = worker and "eventKey" like 'settlement:%') <> 2 then
    raise exception 'Settlement inbox event missing or duplicated';
  end if;
  insert into public.partner_support_tickets ("workerId", category, subject, description)
    values (worker, 'GENERAL', 'Test support', 'Help') returning id into ticket_id;
  perform public.partner_support_reply('00000000-0000-0000-0000-000000000003', ticket_id, 'Response', 'RESOLVED', true);
  if not exists (select 1 from public.partner_inbox where "workerId" = worker and "eventKey" like 'support:%') then
    raise exception 'Support reply inbox event missing';
  end if;
  update public.worker_profiles set "notificationPreferences" = jsonb_set("notificationPreferences", '{promotions}', 'true') where id = worker;
  -- The earlier purge removes approval, so restore it only within this disposable fixture.
  update public.worker_profiles set "isApproved" = true, "approvalStatus" = 'APPROVED' where id = worker;
  perform public.partner_publish_announcement('00000000-0000-0000-0000-000000000003', 'New service', 'Partner news');
  if (select count(*) from public.partner_inbox where "eventKey" like 'announcement:%') <> 1 then
    raise exception 'Announcement opt-in targeting failed';
  end if;
  begin
    perform public.partner_reserve_cashfree('00000000-0000-0000-0000-000000000001', 'job', 'sandbox', true);
    raise exception 'Non-admin reserved a payout';
  exception when raise_exception then if sqlerrm <> 'Super admin required' then raise; end if; end;
  begin
    perform public.partner_publish_announcement('00000000-0000-0000-0000-000000000001', 'Bad news', 'Unauthorized');
    raise exception 'Non-admin published announcement';
  exception when raise_exception then if sqlerrm <> 'Super admin required' then raise; end if; end;
  if exists (select 1 from public.partner_inbox where "workerId" = other_worker) then
    raise exception 'Inbox event sent to another worker';
  end if;
end;
$$;

-- Exercise policies as the API role rather than as the database owner.
grant usage on schema public, auth to authenticated;
grant execute on function auth.uid() to authenticated;
grant select, insert, update, delete on public.users, public.worker_profiles, public.jobs,
  public.worker_services, public.worker_payout_accounts, public.worker_kyc_documents,
  public.booking_assignments, public.partner_inbox to authenticated;
set local role authenticated;
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000001', true);
do $$
declare
  affected integer;
begin
  if (select count(*) from public.worker_profiles) <> 1 then
    raise exception 'Worker profile isolation failed';
  end if;
  if exists (select 1 from public.users where id = '00000000-0000-0000-0000-000000000002') then
    raise exception 'Another user is visible';
  end if;
  if (select count(*) from public.jobs where id = 'job') <> 1 then
    raise exception 'Assigned worker cannot read job';
  end if;
  update public.worker_profiles set "isApproved" = false;
  get diagnostics affected = row_count;
  if affected <> 0 then raise exception 'Worker can modify approval directly'; end if;
end;
$$;
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000002', true);
do $$
begin
  if exists (select 1 from public.jobs where id = 'job') then
    raise exception 'Unassigned worker can read private job';
  end if;
  if exists (select 1 from public.worker_kyc_documents) then
    raise exception 'Unassigned worker can read KYC documents';
  end if;
end;
$$;
reset role;
update public.users set "bannedAt" = now() where id = '00000000-0000-0000-0000-000000000002';
do $$
begin
  begin
    perform public.partner_worker_job_action(
      (select id from public.worker_profiles where "userId" = '00000000-0000-0000-0000-000000000002'),
      'missing-job', 'ACCEPT', '');
    raise exception 'Suspended worker invoked job action';
  exception when others then
    if sqlerrm <> 'Worker account unavailable' then raise; end if;
  end;
  if exists (select 1 from public.worker_profiles where "userId" = '00000000-0000-0000-0000-000000000002' and "isOnline") then
    raise exception 'Suspended worker is online';
  end if;
  begin
    update public.worker_profiles set "isOnline" = true where "userId" = '00000000-0000-0000-0000-000000000002';
    raise exception 'Suspended worker went online';
  exception when others then
    if sqlerrm <> 'Suspended accounts cannot go online' then raise; end if;
  end;
end;
$$;
set local role authenticated;
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000002', true);
do $$
begin
  if exists (select 1 from public.users) or exists (select 1 from public.worker_profiles)
    or exists (select 1 from public.jobs) then
    raise exception 'Suspended account can still read partner data';
  end if;
end;
$$;
reset role;
update public.users set "bannedAt" = null where id = '00000000-0000-0000-0000-000000000002';
do $$
declare definition text := pg_get_functiondef('public.partner_apply_cashfree_status(text,text,numeric,text)'::regprocedure);
begin
  if position('perform 1 from public.partner_job_earnings' in definition) = 0 or
    position('perform 1 from public.partner_job_earnings' in definition) > position('select * into t from public.partner_payout_transfers' in definition) then
    raise exception 'Payout lock order must be earning before transfer';
  end if;
end;
$$;
do $$
declare item public.partner_push_outbox%rowtype;
begin
  select * into item from public.partner_claim_push() limit 1;
  if item.id is null or item."leaseId" is null or item.attempts <> 1 then
    raise exception 'Push claim failed';
  end if;
  if public.partner_finish_push(item.id, gen_random_uuid(), true) then
    raise exception 'Invalid lease accepted';
  end if;
  if not public.partner_finish_push(item.id, item."leaseId", false) then
    raise exception 'Push retry could not be scheduled';
  end if;
  if not exists (select 1 from public.partner_push_outbox where id = item.id and "availableAt" > now()
    and "leaseId" is null and "completedAt" is null) then raise exception 'Push retry missing'; end if;
end;
$$;
do $$
declare inbox_id uuid;
begin
  insert into public.partner_inbox ("workerId", "eventKey", title, body)
    values ((select id from public.worker_profiles limit 1), 'delete-push-test', 'Test', 'Test')
    returning id into inbox_id;
  if not exists (select 1 from public.partner_push_outbox where "eventTable" = 'partner_inbox' and "recordId" = inbox_id::text) then
    raise exception 'Inbox push was not enqueued';
  end if;
  delete from public.partner_inbox where id = inbox_id;
  if exists (select 1 from public.partner_push_outbox where "eventTable" = 'partner_inbox' and "recordId" = inbox_id::text) then
    raise exception 'Deleted inbox push remains';
  end if;
  insert into public.jobs (id, status, type) values ('delete-push-test', 'PENDING', 'PLUMBING');
  delete from public.jobs where id = 'delete-push-test';
  if exists (select 1 from public.partner_push_outbox where "eventTable" = 'jobs' and "recordId" = 'delete-push-test') then
    raise exception 'Deleted job push remains';
  end if;
end;
$$;
rollback;
