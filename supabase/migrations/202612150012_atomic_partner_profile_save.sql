alter table public.worker_profiles
  add column if not exists "workPreferences" jsonb not null default '{}'::jsonb;

drop function if exists public.partner_update_profile_atomic(
  text, text, text, text, text[], text, boolean, text, text, text, text, text,
  text, text, jsonb, timestamp without time zone, timestamp without time zone,
  boolean, text, timestamp without time zone, boolean, text
);

create or replace function public.partner_update_profile_atomic(
  p_worker_id text,
  p_user_id text,
  p_name text,
  p_phone text,
  p_skills text[],
  p_onboarding_step text,
  p_is_online boolean,
  p_category text,
  p_city text,
  p_area text,
  p_availability text,
  p_work_preferences jsonb,
  p_kyc_status text,
  p_approval_status text,
  p_payout_status text,
  p_notification_preferences jsonb,
  p_submitted_for_review_at timestamp without time zone,
  p_now timestamp without time zone,
  p_update_kyc boolean,
  p_kyc_id_type text,
  p_kyc_submitted_at timestamp without time zone,
  p_update_payout boolean,
  p_upi_id text
)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_approved boolean;
begin
  select coalesce("isApproved", false)
  into v_approved
  from public.worker_profiles
  where id = p_worker_id and "userId" = p_user_id
  for update;

  if not found then
    raise exception using message = 'Worker profile not found';
  end if;

  if p_category is not null and p_category <> '' and p_category not in (
    'Electrician', 'Plumber', 'House Help', 'House Cooking', 'Haircut/Grooming',
    'Labour', 'Carpentry', 'Miscellaneous', 'Appliance Repair', 'Pest Control'
  ) then
    raise exception using message = 'Unsupported worker category';
  end if;
  if p_onboarding_step not in ('BASIC_PROFILE', 'KYC', 'SERVICE_CATEGORY', 'WORK_SETUP', 'PAYOUT', 'ADMIN_REVIEW', 'APPROVED') then
    raise exception using message = 'Unsupported onboarding step';
  end if;
  if p_kyc_status not in ('NOT_STARTED', 'SUBMITTED', 'UNDER_REVIEW', 'VERIFIED', 'REJECTED') then
    raise exception using message = 'Unsupported KYC status';
  end if;
  if p_approval_status not in ('NOT_SUBMITTED', 'UNDER_REVIEW', 'APPROVED', 'REJECTED') then
    raise exception using message = 'Unsupported approval status';
  end if;
  if jsonb_typeof(p_notification_preferences) <> 'object' then
    raise exception using message = 'Notification preferences must be an object';
  end if;
  if jsonb_typeof(p_work_preferences) <> 'object' then
    raise exception using message = 'Work preferences must be an object';
  end if;
  if p_update_payout and coalesce(p_upi_id, '') !~ '^[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}$' then
    raise exception using message = 'Invalid UPI ID';
  end if;

  update public.users
  set name = p_name,
      phone = p_phone,
      "userType" = 'WORKER',
      "updatedAt" = p_now
  where id = p_user_id;

  if not found then
    raise exception using message = 'User profile not found';
  end if;

  v_approved := v_approved or p_approval_status = 'APPROVED';
  update public.worker_profiles
  set skills = coalesce(p_skills, skills),
      "onboardingStep" = case when v_approved then 'APPROVED' else p_onboarding_step end,
      "isOnline" = case when v_approved then coalesce(p_is_online, "isOnline") else false end,
      "primaryCategory" = nullif(p_category, ''),
      city = p_city,
      area = p_area,
      availability = p_availability,
      "workPreferences" = p_work_preferences,
      "kycStatus" = p_kyc_status,
      "approvalStatus" = p_approval_status,
      "payoutStatus" = p_payout_status,
      "isApproved" = v_approved,
      "notificationPreferences" = p_notification_preferences,
      "submittedForReviewAt" = case when p_approval_status = 'UNDER_REVIEW' then coalesce(p_submitted_for_review_at, "submittedForReviewAt") else "submittedForReviewAt" end,
      "profileCompletedAt" = coalesce("profileCompletedAt", p_now),
      "updatedAt" = p_now
  where id = p_worker_id and "userId" = p_user_id;

  delete from public.worker_services where "workerId" = p_worker_id;
  insert into public.worker_services ("workerId", "categoryName", "skillName", "serviceName", "updatedAt")
  select p_worker_id, coalesce(nullif(p_category, ''), 'Other'), selected.skill, selected.skill, p_now
  from (
    select distinct btrim(value) as skill
    from jsonb_array_elements_text(coalesce(p_work_preferences->'selectedSkills', '[]'::jsonb)) as skills(value)
    where btrim(value) <> ''
  ) selected;

  if p_update_kyc then
    perform public.partner_save_kyc(
      p_worker_id,
      p_kyc_id_type,
      p_kyc_status,
      null,
      null,
      p_kyc_submitted_at
    );
  end if;

  if p_update_payout then
    insert into public.worker_payout_accounts ("workerId", type, "upiId", "updatedAt")
    values (p_worker_id, 'UPI', p_upi_id, p_now)
    on conflict ("workerId") do update set
      type = 'UPI',
      "upiId" = excluded."upiId",
      "updatedAt" = excluded."updatedAt";
  end if;
end;
$$;

revoke all on function public.partner_update_profile_atomic(
  text, text, text, text, text[], text, boolean, text, text, text, text, jsonb, text,
  text, text, jsonb, timestamp without time zone, timestamp without time zone,
  boolean, text, timestamp without time zone, boolean, text
) from public, anon, authenticated;
grant execute on function public.partner_update_profile_atomic(
  text, text, text, text, text[], text, boolean, text, text, text, text, jsonb, text,
  text, text, jsonb, timestamp without time zone, timestamp without time zone,
  boolean, text, timestamp without time zone, boolean, text
) to service_role;
