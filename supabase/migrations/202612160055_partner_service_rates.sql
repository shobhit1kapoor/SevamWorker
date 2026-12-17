-- Prices are approved by operators, never inferred from legacy estimates.
create table public.partner_service_rates (
  job_type text not null,
  service_name text not null,
  amount_inr integer not null check (amount_inr > 0),
  updated_at timestamptz not null default now(),
  primary key (job_type, service_name)
);
alter table public.partner_service_rates enable row level security;
revoke all on public.partner_service_rates from public, anon, authenticated;
grant all on public.partner_service_rates to service_role;

-- Server-only lookup. The customer writer validates the canonical catalog first.
create function public.partner_service_quote(p_type text, p_service text)
returns integer language sql stable security definer set search_path = public, pg_temp as $$
  select amount_inr from public.partner_service_rates
  where job_type = p_type and service_name = p_service;
$$;
revoke all on function public.partner_service_quote(text,text) from public, anon, authenticated;
grant execute on function public.partner_service_quote(text,text) to service_role;

-- Required bookable combinations; prices remain unset until approved.
create function public.partner_rate_catalog_complete()
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select not exists (
    select 1 from (values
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
    ) as catalog(job_type, services)
    cross join lateral unnest(catalog.services) as skill(service_name)
    where not exists (select 1 from public.partner_service_rates r
      where r.job_type = catalog.job_type and r.service_name = skill.service_name)
  );
$$;
revoke all on function public.partner_rate_catalog_complete() from public, anon, authenticated;
grant execute on function public.partner_rate_catalog_complete() to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160054' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  definition := replace(definition, '202612160054', '202612160055');
  definition := replace(definition, '''requiredObjectsPresent'',',
    '''serviceRatesConfigured'', public.partner_rate_catalog_complete(), ''requiredObjectsPresent'',');
  if position('serviceRatesConfigured' in definition) = 0 then raise exception 'Rate readiness check missing'; end if;
  execute definition;
end;
$$;
