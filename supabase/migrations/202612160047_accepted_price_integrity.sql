create or replace function public.partner_guard_booked_price()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_price numeric;
begin
  if old.status::text = 'PENDING' and new.status::text = 'ACCEPTED' and new."workerId" is not null then
    v_price := coalesce(new."finalPrice", new."estimatedPrice");
    if v_price is null or v_price <= 0 or v_price::text in ('NaN', 'Infinity', '-Infinity')
      or v_price is distinct from coalesce(old."finalPrice", old."estimatedPrice") then
      raise exception 'A valid unchanged job price is required for acceptance';
    end if;
  elsif exists (select 1 from public.partner_job_earnings where "jobId" = old.id) then
    if new."workerId" is distinct from old."workerId"
      or coalesce(new."finalPrice", new."estimatedPrice") is distinct from coalesce(old."finalPrice", old."estimatedPrice")
      or (old.status::text = 'COMPLETED' and new.status::text <> 'COMPLETED') then
      raise exception 'Booked partner earnings require financial reconciliation';
    end if;
  end if;
  if new."workerId" is not null and new.status::text = 'COMPLETED' and old.status::text <> 'COMPLETED' then
    v_price := coalesce(new."finalPrice", new."estimatedPrice");
    if v_price is null or v_price <= 0 or v_price::text in ('NaN', 'Infinity', '-Infinity') then
      raise exception 'A positive job price is required before completion';
    end if;
  end if;
  return new;
end;
$$;

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160046' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160046', '202612160047');
end;
$migration$;
