create or replace function public.partner_guard_job_accept_eligibility()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_worker public.worker_profiles%rowtype;
  v_job_category text;
  v_worker_city text;
  v_job_city text;
  v_worker_area text;
  v_service_area text;
  v_job_area text;
  v_job_service text;
  v_worker_has_services boolean;
begin
  if old.status::text <> 'PENDING'
    or new.status::text <> 'ACCEPTED'
    or new."workerId" is null then
    return new;
  end if;

  select * into v_worker
  from public.worker_profiles
  where id = new."workerId"
  for update;
  if not found then
    raise exception using message = 'Worker not found';
  end if;

  v_job_category := case upper(new.type::text)
    when 'PLUMBING' then 'Plumber'
    when 'ELECTRICAL' then 'Electrician'
    when 'CLEANING' then 'House Help'
    when 'COOKING' then 'House Cooking'
    when 'LABOUR' then 'Labour'
    when 'CARPENTRY' then 'Carpentry'
    when 'GROOMING' then 'Haircut/Grooming'
    when 'APPLIANCE_REPAIR' then 'Appliance Repair'
    when 'PEST_CONTROL' then 'Pest Control'
    when 'OTHER' then 'Miscellaneous'
    when 'MISCELLANEOUS' then 'Miscellaneous'
    else null
  end;
  if v_job_category is null or v_worker."primaryCategory" is distinct from v_job_category then
    raise exception using message = 'Job is outside the worker service category';
  end if;

  v_worker_city := regexp_replace(lower(trim(coalesce(v_worker.city, ''))), '[^a-z0-9]', '', 'g');
  v_job_city := regexp_replace(lower(trim(coalesce(new.city, ''))), '[^a-z0-9]', '', 'g');
  v_worker_area := regexp_replace(lower(trim(coalesce(v_worker.area, ''))), '[^a-z0-9]', '', 'g');
  v_service_area := regexp_replace(lower(trim(coalesce(v_worker."workPreferences"->>'serviceArea', ''))), '[^a-z0-9]', '', 'g');
  v_job_area := regexp_replace(lower(trim(coalesce(new.area, ''))), '[^a-z0-9]', '', 'g');

  if v_job_city = '' and v_job_area = '' then
    raise exception using message = 'Job location is unavailable';
  end if;
  if v_job_city <> '' and v_job_city is distinct from v_worker_city then
    raise exception using message = 'Job is outside the worker service city';
  end if;
  if v_job_area <> '' and not (
    (v_worker_area <> '' and (position(v_job_area in v_worker_area) > 0 or position(v_worker_area in v_job_area) > 0))
    or (v_service_area <> '' and (position(v_job_area in v_service_area) > 0 or position(v_service_area in v_job_area) > 0))
  ) then
    raise exception using message = 'Job is outside the worker service area';
  end if;

  v_job_service := regexp_replace(lower(trim(coalesce(to_jsonb(new)->>'serviceName', ''))), '[^a-z0-9]', '', 'g');
  if v_job_service <> '' then
    select exists (
      select 1 from public.worker_services
      where "workerId" = v_worker.id and "isActive" is true
    ) into v_worker_has_services;
    if v_worker_has_services and not exists (
      select 1 from public.worker_services
      where "workerId" = v_worker.id
        and "isActive" is true
        and "categoryName" = v_job_category
        and (
          position(v_job_service in regexp_replace(lower(trim(coalesce(nullif("serviceName", ''), "skillName", ''))), '[^a-z0-9]', '', 'g')) > 0
          or position(regexp_replace(lower(trim(coalesce(nullif("serviceName", ''), "skillName", ''))), '[^a-z0-9]', '', 'g') in v_job_service) > 0
        )
    ) then
      raise exception using message = 'Job is outside the worker selected services';
    end if;
  end if;

  return new;
end;
$$;

revoke all on function public.partner_guard_job_accept_eligibility() from public, anon, authenticated;
grant execute on function public.partner_guard_job_accept_eligibility() to service_role;

drop trigger if exists partner_job_accept_eligibility_guard on public.jobs;
create trigger partner_job_accept_eligibility_guard
before update of status, "workerId" on public.jobs
for each row execute function public.partner_guard_job_accept_eligibility();
