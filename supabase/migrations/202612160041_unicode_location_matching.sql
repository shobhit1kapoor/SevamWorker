-- Preserve non-ASCII location names while ignoring ASCII punctuation and spaces.
create function public.partner_normalize_location(p_value text)
returns text language sql immutable set search_path = public, pg_temp as $$
  select translate(lower(trim(coalesce(p_value, ''))), (
    select string_agg(chr(n), '') from generate_series(1, 127) n
    where n not between 48 and 57 and n not between 65 and 90 and n not between 97 and 122
  ), '');
$$;
revoke all on function public.partner_normalize_location(text) from public, anon, authenticated;
grant execute on function public.partner_normalize_location(text) to service_role;

-- Replace only the four location expressions in the existing guarded transition.
do $migration$
declare definition text; field text; source text;
begin
  select pg_get_functiondef('public.partner_guard_job_accept_eligibility()'::regprocedure) into definition;
  foreach field in array array['city', 'area'] loop
    foreach source in array array['v_worker', 'new'] loop
      if position(format('regexp_replace(lower(trim(coalesce(%s.%I, ''''))), ''[^a-z0-9]'', '''', ''g'')', source, field) in definition) = 0 then
        raise exception 'Location guard expression missing: %.%', source, field;
      end if;
      definition := replace(definition,
        format('regexp_replace(lower(trim(coalesce(%s.%I, ''''))), ''[^a-z0-9]'', '''', ''g'')', source, field),
        format('public.partner_normalize_location(%s.%I)', source, field));
    end loop;
  end loop;
  if position('regexp_replace(lower(trim(coalesce(v_worker."workPreferences"->>''serviceArea'', ''''))), ''[^a-z0-9]'', '''', ''g'')' in definition) = 0 then
    raise exception 'Service area guard expression missing';
  end if;
  definition := replace(definition,
    'regexp_replace(lower(trim(coalesce(v_worker."workPreferences"->>''serviceArea'', ''''))), ''[^a-z0-9]'', '''', ''g'')',
    'public.partner_normalize_location(v_worker."workPreferences"->>''serviceArea'')');
  execute definition;
end;
$migration$;

-- The deployment gate must also verify that the guard uses the new normalizer.
do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160040' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  definition := replace(definition, '202612160040', '202612160041');
  definition := replace(definition, '''multiCategoryCoverage'',',
    '''unicodeLocationGuard'', coalesce(position(''partner_normalize_location'' in pg_get_functiondef(to_regprocedure(''public.partner_guard_job_accept_eligibility()''))) > 0, false), ''multiCategoryCoverage'',');
  execute definition;
end;
$migration$;
