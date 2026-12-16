-- Keep the existing primary-category API while storing all reviewed skills in worker_services.
alter function public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text,jsonb)
  rename to partner_update_profile_with_bank;
revoke all on function public.partner_update_profile_with_bank(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text,jsonb) from public, anon, authenticated, service_role;

create function public.partner_update_profile_atomic(
  p_worker_id text, p_user_id text, p_name text, p_phone text, p_skills text[],
  p_onboarding_step text, p_is_online boolean, p_category text, p_city text, p_area text,
  p_availability text, p_work_preferences jsonb, p_kyc_status text, p_approval_status text,
  p_payout_status text, p_notification_preferences jsonb, p_submitted_for_review_at timestamp,
  p_now timestamp, p_update_kyc boolean, p_kyc_id_type text, p_kyc_submitted_at timestamp,
  p_update_payout boolean, p_upi_id text, p_bank jsonb default null
) returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare item record;
begin
  perform public.partner_update_profile_with_bank(p_worker_id,p_user_id,p_name,p_phone,p_skills,
    p_onboarding_step,p_is_online,p_category,p_city,p_area,p_availability,p_work_preferences,
    p_kyc_status,p_approval_status,p_payout_status,p_notification_preferences,p_submitted_for_review_at,
    p_now,p_update_kyc,p_kyc_id_type,p_kyc_submitted_at,p_update_payout,p_upi_id,p_bank);
  if jsonb_typeof(p_work_preferences->'additionalServices') = 'object' then
    for item in select key, value from jsonb_each(p_work_preferences->'additionalServices') loop
      if item.key = p_category or jsonb_typeof(item.value) <> 'array' then raise exception 'Invalid additional services'; end if;
      insert into public.worker_services ("workerId","categoryName","skillName","serviceName","updatedAt")
      select p_worker_id,item.key,skill,skill,p_now from (
        select distinct btrim(value) as skill from jsonb_array_elements_text(item.value)
      ) s where skill <> '';
    end loop;
  end if;
end;
$$;
revoke all on function public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text,jsonb) from public, anon, authenticated;
grant execute on function public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text,jsonb) to service_role;

-- Include secondary coverage in review decisions and retain the existing active-job lock.
create function public.partner_review_additional_services(p_value jsonb)
returns jsonb language sql immutable set search_path = public, pg_temp as $$
  select coalesce(jsonb_object_agg(key, public.partner_review_service_set(value)), '{}'::jsonb)
  from jsonb_each(case when jsonb_typeof(p_value) = 'object' then p_value else '{}'::jsonb end)
  where jsonb_array_length(public.partner_review_service_set(value)) > 0;
$$;
revoke all on function public.partner_review_additional_services(jsonb) from public, anon, authenticated;

create or replace function public.partner_require_review_on_material_change()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old."approvalStatus" = 'APPROVED' and new."approvalStatus" = 'APPROVED' and (
    new."primaryCategory" is distinct from old."primaryCategory" or
    new.city is distinct from old.city or new.area is distinct from old.area or
    public.partner_review_service_set(new."workPreferences"->'selectedSkills') is distinct from
      public.partner_review_service_set(old."workPreferences"->'selectedSkills') or
    public.partner_review_additional_services(new."workPreferences"->'additionalServices') is distinct from
      public.partner_review_additional_services(old."workPreferences"->'additionalServices') or
    new."workPreferences"->>'serviceArea' is distinct from old."workPreferences"->>'serviceArea'
  ) then
    if exists (select 1 from public.jobs where "workerId" = old.id and status::text in ('ACCEPTED','IN_PROGRESS')) then
      raise exception 'Complete active jobs before changing service coverage';
    end if;
    new."approvalStatus" := 'UNDER_REVIEW'; new."kycStatus" := 'UNDER_REVIEW';
    new."onboardingStep" := 'ADMIN_REVIEW'; new."isApproved" := false; new."isOnline" := false;
    new."onlineUntil" := null; new."onlineSessionEndsAt" := null;
    new."submittedForReviewAt" := now() at time zone 'utc';
  end if;
  return new;
end;
$$;

-- Eligibility must match the job's category, not only the primary category.
do $migration$
declare definition text; anchor text := 'if v_category is null or v_worker."primaryCategory" is distinct from v_category then';
begin
  select pg_get_functiondef('public.partner_guard_job_accept_eligibility()'::regprocedure) into definition;
  if position(anchor in definition) = 0 then raise exception 'Eligibility guard anchor missing'; end if;
  execute replace(definition, anchor, 'if v_category is null then');
end;
$migration$;
