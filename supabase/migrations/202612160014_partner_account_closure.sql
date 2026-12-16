create table if not exists public.partner_closure_requests (
  "workerId" text primary key references public.worker_profiles(id),
  status text not null default 'REQUESTED' check (status in ('REQUESTED', 'REVIEWED', 'CANCELLED')),
  "requestedAt" timestamptz not null default now(),
  "reviewedAt" timestamptz
);
alter table public.partner_closure_requests enable row level security;
revoke all on public.partner_closure_requests from public, anon, authenticated;
grant select on public.partner_closure_requests to service_role;

create or replace function public.partner_request_closure(p_worker_id text)
returns text language plpgsql security definer set search_path = public, pg_temp as $$
begin
  perform 1 from public.worker_profiles where id = p_worker_id for update;
  if not found then raise exception 'Worker not found'; end if;
  if exists (select 1 from public.jobs where "workerId" = p_worker_id and status::text in ('ACCEPTED', 'IN_PROGRESS')) then
    raise exception 'Complete active jobs before requesting closure';
  end if;
  update public.worker_profiles set "isOnline" = false, "onlineUntil" = null, "onlineSessionEndsAt" = null where id = p_worker_id;
  insert into public.partner_closure_requests ("workerId") values (p_worker_id)
  on conflict ("workerId") do update set status = 'REQUESTED', "requestedAt" = now(), "reviewedAt" = null
    where partner_closure_requests.status = 'CANCELLED';
  return (select status from public.partner_closure_requests where "workerId" = p_worker_id);
end;
$$;
revoke all on function public.partner_request_closure(text) from public, anon, authenticated;
grant execute on function public.partner_request_closure(text) to service_role;

create or replace function public.partner_cancel_closure(p_worker_id text)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
begin
  perform 1 from public.worker_profiles where id = p_worker_id for update;
  update public.partner_closure_requests set status = 'CANCELLED'
  where "workerId" = p_worker_id and status = 'REQUESTED';
  return found;
end;
$$;
revoke all on function public.partner_cancel_closure(text) from public, anon, authenticated;
grant execute on function public.partner_cancel_closure(text) to service_role;

create or replace function public.partner_guard_closure_availability()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if new."isOnline" is true and exists (
    select 1 from public.partner_closure_requests where "workerId" = new.id and status in ('REQUESTED', 'REVIEWED')
  ) then raise exception 'Account closure is pending'; end if;
  return new;
end;
$$;
revoke all on function public.partner_guard_closure_availability() from public, anon, authenticated;
drop trigger if exists partner_closure_availability on public.worker_profiles;
create trigger partner_closure_availability before update of "isOnline", "onlineUntil" on public.worker_profiles
for each row execute function public.partner_guard_closure_availability();
