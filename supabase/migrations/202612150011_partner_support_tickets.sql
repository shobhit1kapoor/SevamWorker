create table if not exists public.partner_support_tickets (
  id uuid primary key default gen_random_uuid(),
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  category text not null check (category in ('GENERAL', 'JOB', 'PAYMENT', 'ACCOUNT', 'TECHNICAL')),
  subject text not null check (length(subject) between 3 and 160),
  description text not null check (length(description) between 1 and 4000),
  status text not null default 'OPEN' check (status in ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
  "createdAt" timestamptz not null default now(),
  "updatedAt" timestamptz not null default now()
);

create index if not exists partner_support_worker_created_idx
  on public.partner_support_tickets ("workerId", "createdAt" desc);

alter table public.partner_support_tickets enable row level security;

drop policy if exists "Workers can read their support tickets" on public.partner_support_tickets;
create policy "Workers can read their support tickets"
on public.partner_support_tickets for select to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);

drop policy if exists "Restrict partner support ticket owner" on public.partner_support_tickets;
create policy "Restrict partner support ticket owner"
on public.partner_support_tickets as restrictive for select to anon, authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);

drop policy if exists "Deny direct partner support inserts" on public.partner_support_tickets;
create policy "Deny direct partner support inserts"
on public.partner_support_tickets as restrictive for insert to anon, authenticated
with check (false);

drop policy if exists "Deny direct partner support updates" on public.partner_support_tickets;
create policy "Deny direct partner support updates"
on public.partner_support_tickets as restrictive for update to anon, authenticated
using (false) with check (false);

drop policy if exists "Deny direct partner support deletes" on public.partner_support_tickets;
create policy "Deny direct partner support deletes"
on public.partner_support_tickets as restrictive for delete to anon, authenticated
using (false);
