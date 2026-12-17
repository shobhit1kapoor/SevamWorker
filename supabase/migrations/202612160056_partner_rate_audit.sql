create function public.partner_rate_catalog()
returns table(job_type text, service_name text) language sql immutable set search_path = public, pg_temp as $$
  select job_type, unnest(services) from (values
    ('ELECTRICAL', array['Wiring','Fan install','Light fitting','Geyser repair','MCB repair']),
    ('PLUMBING', array['Pipe repair','Tap repair','Leak repair','Drain cleaning','Bathroom fitting','Water tank cleaning','Toilet repair']),
    ('CLEANING', array['Daily cleaning','Deep cleaning','Dish washing','Laundry','Senior help']),
    ('COOKING', array['Daily cooking','One-time cooking','Vegetarian','Non-vegetarian','North Indian','South Indian']),
    ('GROOMING', array['Men''s haircut','Women''s haircut','Facial','Massage','Mehendi','Waxing']),
    ('LABOUR', array['Loading','Unloading','House shifting','Gardening','Construction help']),
    ('CARPENTRY', array['Furniture repair','Door repair','Cabinet repair','Shelf installation','Furniture assembly']),
    ('OTHER', array['Small repairs','Appliance shifting','Errand help','General home assistance','Other custom service']),
    ('APPLIANCE_REPAIR', array['AC service','Washing machine repair','Refrigerator repair','Microwave repair','RO repair']),
    ('PEST_CONTROL', array['General pest control','Cockroach control','Ant control','Bed bug treatment','Kitchen pest treatment'])
  ) catalog(job_type, services);
$$;
revoke all on function public.partner_rate_catalog() from public, anon, authenticated;
grant execute on function public.partner_rate_catalog() to service_role;

create or replace function public.partner_rate_catalog_complete()
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select not exists (select 1 from public.partner_rate_catalog() c where not exists (
    select 1 from public.partner_service_rates r where r.job_type = c.job_type and r.service_name = c.service_name));
$$;

create table public.partner_rate_audit (
  id bigint generated always as identity primary key,
  job_type text not null, service_name text not null,
  old_amount integer, new_amount integer not null check (new_amount > 0),
  changed_by uuid not null references auth.users(id),
  reason text not null check (length(trim(reason)) between 3 and 500),
  changed_at timestamptz not null default now()
);
alter table public.partner_rate_audit enable row level security;
revoke all on public.partner_rate_audit from public, anon, authenticated;
grant select on public.partner_rate_audit to service_role;

create function public.partner_set_service_rate(p_admin uuid, p_type text, p_service text, p_amount integer, p_reason text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare previous integer;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  if p_amount is null or p_amount not between 1 and 1000000 or
    coalesce(length(trim(p_reason)),0) not between 3 and 500 or not exists (
      select 1 from public.partner_rate_catalog() c where c.job_type = p_type and c.service_name = p_service
    ) then raise exception 'Invalid rate'; end if;
  perform pg_advisory_xact_lock(hashtextextended(p_type || ':' || p_service, 0));
  select amount_inr into previous from public.partner_service_rates where job_type = p_type and service_name = p_service;
  insert into public.partner_service_rates(job_type,service_name,amount_inr) values (p_type,p_service,p_amount)
    on conflict (job_type,service_name) do update set amount_inr = excluded.amount_inr, updated_at = now();
  insert into public.partner_rate_audit(job_type,service_name,old_amount,new_amount,changed_by,reason)
    values (p_type,p_service,previous,p_amount,p_admin,trim(p_reason));
end;
$$;
revoke all on function public.partner_set_service_rate(uuid,text,text,integer,text) from public, anon, authenticated;
grant execute on function public.partner_set_service_rate(uuid,text,text,integer,text) to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160055' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160055', '202612160056');
end;
$$;
