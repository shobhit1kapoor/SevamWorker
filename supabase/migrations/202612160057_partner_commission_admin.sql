create table public.partner_commission_audit (
  id bigint generated always as identity primary key,
  old_basis_points integer, new_basis_points integer not null check (new_basis_points between 0 and 10000),
  changed_by uuid not null references auth.users(id),
  reason text not null check (length(trim(reason)) between 3 and 500),
  changed_at timestamptz not null default now()
);
alter table public.partner_commission_audit enable row level security;
revoke all on public.partner_commission_audit from public, anon, authenticated;
grant select on public.partner_commission_audit to service_role;

create function public.partner_set_commission(p_admin uuid, p_basis_points integer, p_reason text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare previous integer;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  if p_basis_points is null or p_basis_points not between 0 and 10000 or
    coalesce(length(trim(p_reason)), 0) not between 3 and 500 then raise exception 'Invalid commission'; end if;
  -- Serialize initial creation too; acceptance takes a shared lock on the policy row.
  perform pg_advisory_xact_lock(74539057);
  select worker_basis_points into previous from public.partner_earning_policy where singleton for update;
  insert into public.partner_earning_policy(singleton,worker_basis_points) values (true,p_basis_points)
    on conflict (singleton) do update set worker_basis_points = excluded.worker_basis_points, updated_at = now();
  insert into public.partner_commission_audit(old_basis_points,new_basis_points,changed_by,reason)
    values (previous,p_basis_points,p_admin,trim(p_reason));
end;
$$;
revoke all on function public.partner_set_commission(uuid,integer,text) from public, anon, authenticated;
grant execute on function public.partner_set_commission(uuid,integer,text) to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160056' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160056', '202612160057');
end;
$$;
