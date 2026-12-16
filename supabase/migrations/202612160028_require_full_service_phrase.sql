-- A generic job name must not qualify for a more specific selected skill.
create or replace function public.partner_guard_job_accept_eligibility()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_worker public.worker_profiles%rowtype;
  v_category text;
  v_city text;
  v_job_city text;
  v_area text;
  v_service_area text;
  v_job_area text;
  v_service text;
begin
  if old.status::text <> 'PENDING' or new.status::text <> 'ACCEPTED' or new."workerId" is null then
    return new;
  end if;
  select * into v_worker from public.worker_profiles where id = new."workerId" for update;
  if not found then raise exception 'Worker not found'; end if;
  v_category := case upper(new.type::text)
    when 'PLUMBING' then 'Plumber' when 'ELECTRICAL' then 'Electrician'
    when 'CLEANING' then 'House Help' when 'COOKING' then 'House Cooking'
    when 'LABOUR' then 'Labour' when 'CARPENTRY' then 'Carpentry'
    when 'GROOMING' then 'Haircut/Grooming' when 'APPLIANCE_REPAIR' then 'Appliance Repair'
    when 'PEST_CONTROL' then 'Pest Control' when 'OTHER' then 'Miscellaneous'
    when 'MISCELLANEOUS' then 'Miscellaneous' else null end;
  if v_category is null or v_worker."primaryCategory" is distinct from v_category then
    raise exception 'Job is outside the worker service category';
  end if;
  v_city := regexp_replace(lower(trim(coalesce(v_worker.city, ''))), '[^a-z0-9]', '', 'g');
  v_job_city := regexp_replace(lower(trim(coalesce(new.city, ''))), '[^a-z0-9]', '', 'g');
  v_area := regexp_replace(lower(trim(coalesce(v_worker.area, ''))), '[^a-z0-9]', '', 'g');
  v_service_area := regexp_replace(lower(trim(coalesce(v_worker."workPreferences"->>'serviceArea', ''))), '[^a-z0-9]', '', 'g');
  v_job_area := regexp_replace(lower(trim(coalesce(new.area, ''))), '[^a-z0-9]', '', 'g');
  if v_job_city = '' and v_job_area = '' then raise exception 'Job location is unavailable'; end if;
  if v_job_city <> '' and v_job_city is distinct from v_city then
    raise exception 'Job is outside the worker service city';
  end if;
  if v_job_area <> '' and not (
    (v_area <> '' and (position(v_job_area in v_area) > 0 or position(v_area in v_job_area) > 0))
    or (v_service_area <> '' and (position(v_job_area in v_service_area) > 0 or position(v_service_area in v_job_area) > 0))
  ) then raise exception 'Job is outside the worker service area'; end if;
  v_service := regexp_replace(lower(trim(coalesce(to_jsonb(new)->>'serviceName', ''))), '[^a-z0-9]', '', 'g');
  if v_service = '' or not exists (
    select 1 from public.worker_services
    where "workerId" = v_worker.id and "isActive" is true and "categoryName" = v_category
      and regexp_replace(lower(trim(coalesce(nullif("serviceName", ''), "skillName", ''))), '[^a-z0-9]', '', 'g') <> ''
      and position(regexp_replace(lower(trim(coalesce(nullif("serviceName", ''), "skillName", ''))), '[^a-z0-9]', '', 'g') in v_service) > 0
  ) then raise exception 'Job is outside the worker selected services'; end if;
  return new;
end;
$$;
revoke all on function public.partner_guard_job_accept_eligibility() from public, anon, authenticated;
grant execute on function public.partner_guard_job_accept_eligibility() to service_role;
