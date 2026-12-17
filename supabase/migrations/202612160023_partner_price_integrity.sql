-- A completed partner earning must be based on an explicit positive price.
create function public.partner_guard_booked_price()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_price numeric;
begin
  if new."workerId" is not null and new.status::text = 'COMPLETED' and old.status::text <> 'COMPLETED' then
    v_price := coalesce(new."finalPrice", new."estimatedPrice");
    if v_price is null or v_price <= 0 or v_price::text in ('NaN', 'Infinity', '-Infinity') then
      raise exception 'A positive job price is required before completion';
    end if;
  elsif old.status::text = 'COMPLETED' and exists (
    select 1 from public.partner_job_earnings where "jobId" = old.id and "completedAt" is not null
  ) then
    if new."workerId" is distinct from old."workerId" or new.status::text <> 'COMPLETED'
      or coalesce(new."finalPrice", new."estimatedPrice") is distinct from coalesce(old."finalPrice", old."estimatedPrice") then
      raise exception 'Booked partner earnings require financial reconciliation';
    end if;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_guard_booked_price() from public, anon, authenticated;
create trigger partner_guard_booked_price before update of status, "workerId", "finalPrice", "estimatedPrice" on public.jobs
for each row execute function public.partner_guard_booked_price();
