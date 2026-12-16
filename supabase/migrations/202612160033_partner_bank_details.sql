-- Bank destinations are encrypted by the Edge Function; only a reference is exposed to reviewers.
alter table public.worker_payout_accounts add column if not exists "bankCiphertext" text;
alter table public.worker_payout_accounts add column if not exists "bankReference" uuid;

create function public.partner_reset_bank_verification()
returns trigger language plpgsql set search_path = public, pg_temp as $$
begin
  if new."bankReference" is distinct from old."bankReference" then new."isVerified" := false; end if;
  if new.type = 'UPI' then
    new."bankCiphertext" := null;
    new."bankReference" := null;
    new."bankName" := null;
    new."accountHolderName" := null;
    new."accountLast4" := null;
    new.ifsc := null;
  end if;
  return new;
end;
$$;
create trigger partner_reset_bank_verification before update on public.worker_payout_accounts
for each row execute function public.partner_reset_bank_verification();
revoke all on function public.partner_reset_bank_verification() from public, anon, authenticated;

alter function public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text)
  rename to partner_update_profile_internal;
revoke all on function public.partner_update_profile_internal(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text) from public, anon, authenticated, service_role;

create function public.partner_update_profile_atomic(
  p_worker_id text, p_user_id text, p_name text, p_phone text, p_skills text[],
  p_onboarding_step text, p_is_online boolean, p_category text, p_city text, p_area text,
  p_availability text, p_work_preferences jsonb, p_kyc_status text, p_approval_status text,
  p_payout_status text, p_notification_preferences jsonb, p_submitted_for_review_at timestamp,
  p_now timestamp, p_update_kyc boolean, p_kyc_id_type text, p_kyc_submitted_at timestamp,
  p_update_payout boolean, p_upi_id text, p_bank jsonb default null
) returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if p_bank is not null and (
    coalesce(p_bank->>'ciphertext', '') = '' or coalesce(p_bank->>'last4', '') !~ '^[0-9]{4}$'
    or coalesce(p_bank->>'ifsc', '') !~ '^[A-Z]{4}0[A-Z0-9]{6}$'
    or length(trim(coalesce(p_bank->>'holder', ''))) not between 2 and 120
    or length(trim(coalesce(p_bank->>'name', ''))) not between 2 and 120
  ) then raise exception 'Invalid bank details'; end if;
  perform public.partner_update_profile_internal(
    p_worker_id,p_user_id,p_name,p_phone,p_skills,p_onboarding_step,p_is_online,p_category,p_city,p_area,
    p_availability,p_work_preferences,p_kyc_status,p_approval_status,p_payout_status,p_notification_preferences,
    p_submitted_for_review_at,p_now,p_update_kyc,p_kyc_id_type,p_kyc_submitted_at,
    p_update_payout and p_bank is null,p_upi_id
  );
  if p_bank is not null then
    insert into public.worker_payout_accounts
      ("workerId",type,"bankCiphertext","bankReference","bankName","accountHolderName","accountLast4",ifsc,"isVerified","updatedAt")
    values (p_worker_id,'BANK',p_bank->>'ciphertext',gen_random_uuid(),p_bank->>'name',p_bank->>'holder',
      p_bank->>'last4',p_bank->>'ifsc',false,p_now)
    on conflict ("workerId") do update set type = 'BANK', "upiId" = null,
      "bankCiphertext" = excluded."bankCiphertext", "bankReference" = excluded."bankReference",
      "bankName" = excluded."bankName", "accountHolderName" = excluded."accountHolderName",
      "accountLast4" = excluded."accountLast4", ifsc = excluded.ifsc, "isVerified" = false, "updatedAt" = p_now;
  end if;
end;
$$;
revoke all on function public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text,jsonb) from public, anon, authenticated;
grant execute on function public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text,jsonb) to service_role;

-- Existing review checks must accept either a valid UPI or a stored bank destination.
do $migration$
declare definition text; anchor text := 'coalesce(v_payout."upiId", '''') !~ ''^[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}$''';
begin
  select pg_get_functiondef('public.partner_admin_review_worker(uuid,text,text,text)'::regprocedure) into definition;
  if position(anchor in definition) = 0 then raise exception 'Bank review anchor missing'; end if;
  execute replace(definition, anchor, '(' || anchor || ' and not coalesce(v_payout.type = ''BANK'' and v_payout."bankCiphertext" is not null and v_payout."bankReference" is not null, false))');
end;
$migration$;

create function public.partner_verify_bank_payout(p_admin uuid, p_worker text, p_reference uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  update public.worker_payout_accounts set "isVerified" = true
    where "workerId" = p_worker and type = 'BANK' and "bankReference" = p_reference and "bankCiphertext" is not null;
  if not found then raise exception 'Destination changed'; end if;
  insert into public.partner_payout_verifications ("workerId", vpa, "verifiedBy")
    values (p_worker, 'BANK:' || p_reference::text, p_admin);
end;
$$;
revoke all on function public.partner_verify_bank_payout(uuid,text,uuid) from public, anon, authenticated;
grant execute on function public.partner_verify_bank_payout(uuid,text,uuid) to service_role;

create table public.partner_bank_access_audit (
  id uuid primary key default gen_random_uuid(),
  "workerId" text not null references public.worker_profiles(id),
  "reference" uuid not null,
  "accessedBy" uuid not null references auth.users(id),
  "accessedAt" timestamptz not null default now()
);
alter table public.partner_bank_access_audit enable row level security;
revoke all on public.partner_bank_access_audit from public, anon, authenticated;
grant insert on public.partner_bank_access_audit to service_role;

-- Manual bank settlement requires the currently stored destination to be verified.
alter function public.partner_admin_record_settlement(uuid,text,text,text,numeric)
  rename to partner_admin_record_settlement_internal;
revoke all on function public.partner_admin_record_settlement_internal(uuid,text,text,text,numeric)
  from public, anon, authenticated, service_role;
create function public.partner_admin_record_settlement(p_admin uuid, p_job text, p_provider text, p_reference text, p_amount numeric)
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare v_worker text;
begin
  select "workerId" into v_worker from public.partner_job_earnings where "jobId" = p_job for update;
  perform 1 from public.worker_payout_accounts where "workerId" = v_worker for update;
  if exists (select 1 from public.worker_payout_accounts where "workerId" = v_worker and type = 'BANK' and not "isVerified") then
    raise exception 'Bank destination must be verified';
  end if;
  return public.partner_admin_record_settlement_internal(p_admin,p_job,p_provider,p_reference,p_amount);
end;
$$;
revoke all on function public.partner_admin_record_settlement(uuid,text,text,text,numeric) from public, anon, authenticated;
grant execute on function public.partner_admin_record_settlement(uuid,text,text,text,numeric) to service_role;
