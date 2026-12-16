create table if not exists public.partner_device_tokens (
  token text primary key,
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  platform text not null check (platform = 'ANDROID'),
  "createdAt" timestamp without time zone not null default current_timestamp,
  "lastSeenAt" timestamp without time zone not null default current_timestamp
);

create index if not exists partner_device_tokens_worker_idx
  on public.partner_device_tokens("workerId", "lastSeenAt" desc);

alter table public.partner_device_tokens enable row level security;

drop policy if exists "Workers can read their device tokens" on public.partner_device_tokens;
create policy "Workers can read their device tokens"
on public.partner_device_tokens for select to authenticated
using ("workerId" in (select id from public.worker_profiles where "userId" = auth.uid()::text));

drop policy if exists "Restrict device tokens to owner" on public.partner_device_tokens;
create policy "Restrict device tokens to owner"
on public.partner_device_tokens as restrictive for select to anon, authenticated
using ("workerId" in (select id from public.worker_profiles where "userId" = auth.uid()::text));

drop policy if exists "Deny direct token inserts" on public.partner_device_tokens;
create policy "Deny direct token inserts"
on public.partner_device_tokens as restrictive for insert to anon, authenticated
with check (false);

drop policy if exists "Deny direct token updates" on public.partner_device_tokens;
create policy "Deny direct token updates"
on public.partner_device_tokens as restrictive for update to anon, authenticated
using (false) with check (false);

drop policy if exists "Deny direct token deletes" on public.partner_device_tokens;
create policy "Deny direct token deletes"
on public.partner_device_tokens as restrictive for delete to anon, authenticated
using (false);
