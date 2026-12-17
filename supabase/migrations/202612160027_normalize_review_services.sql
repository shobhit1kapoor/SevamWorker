-- Service selections are sets; changing their order must not revoke approval.
create function public.partner_review_service_set(p_value jsonb)
returns jsonb language sql immutable set search_path = public, pg_temp as $$
  select coalesce(jsonb_agg(value order by value), '[]'::jsonb)
  from (select distinct value from jsonb_array_elements_text(
    case when jsonb_typeof(p_value) = 'array' then p_value else '[]'::jsonb end
  )) selections;
$$;
revoke all on function public.partner_review_service_set(jsonb) from public, anon, authenticated;

create or replace function public.partner_require_review_on_material_change()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old."approvalStatus" = 'APPROVED' and new."approvalStatus" = 'APPROVED' and (
    new."primaryCategory" is distinct from old."primaryCategory" or
    new.city is distinct from old.city or new.area is distinct from old.area or
    public.partner_review_service_set(new."workPreferences"->'selectedSkills') is distinct from
      public.partner_review_service_set(old."workPreferences"->'selectedSkills') or
    new."workPreferences"->'serviceArea' is distinct from old."workPreferences"->'serviceArea'
  ) then
    if exists (select 1 from public.jobs where "workerId" = old.id and status::text in ('ACCEPTED', 'IN_PROGRESS')) then
      raise exception 'Complete active jobs before changing service coverage';
    end if;
    new."approvalStatus" := 'UNDER_REVIEW';
    new."kycStatus" := 'UNDER_REVIEW';
    new."onboardingStep" := 'ADMIN_REVIEW';
    new."isApproved" := false;
    new."isOnline" := false;
    new."onlineUntil" := null;
    new."onlineSessionEndsAt" := null;
    new."submittedForReviewAt" := now() at time zone 'utc';
  end if;
  return new;
end;
$$;
revoke all on function public.partner_require_review_on_material_change() from public, anon, authenticated;
