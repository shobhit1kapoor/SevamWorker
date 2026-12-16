create table if not exists public.partner_closure_reviews (
  id uuid primary key default gen_random_uuid(),
  "workerId" text not null references public.worker_profiles(id),
  "reviewedBy" uuid not null references auth.users(id),
  reason text not null check (length(trim(reason)) between 10 and 1000),
  "reviewedAt" timestamptz not null default now()
);
alter table public.partner_closure_reviews enable row level security;
revoke all on public.partner_closure_reviews from public, anon, authenticated;
grant select on public.partner_closure_reviews to service_role;

create or replace function public.partner_review_closure(p_admin uuid, p_worker text, p_reason text)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  if coalesce(length(trim(p_reason)), 0) not between 10 and 1000 then raise exception 'Review reason required'; end if;
  perform 1 from public.worker_profiles where id = p_worker for update;
  update public.partner_closure_requests set status = 'REVIEWED', "reviewedAt" = now()
  where "workerId" = p_worker and status = 'REQUESTED';
  if not found then raise exception 'Closure request not found'; end if;
  insert into public.partner_closure_reviews ("workerId", "reviewedBy", reason)
  values (p_worker, p_admin, trim(p_reason));
  return true;
end;
$$;
revoke all on function public.partner_review_closure(uuid, text, text) from public, anon, authenticated;
grant execute on function public.partner_review_closure(uuid, text, text) to service_role;
