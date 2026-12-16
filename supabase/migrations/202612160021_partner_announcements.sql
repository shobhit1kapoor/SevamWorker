create table public.partner_announcements (
  id uuid primary key default gen_random_uuid(),
  title text not null check (length(trim(title)) between 3 and 100),
  body text not null check (length(trim(body)) between 1 and 1000),
  "publishedBy" uuid not null references auth.users(id),
  "publishedAt" timestamptz not null default now()
);
alter table public.partner_announcements enable row level security;
revoke all on public.partner_announcements from public, anon, authenticated;
grant select on public.partner_announcements to service_role;

create or replace function public.partner_publish_announcement(p_admin uuid, p_title text, p_body text)
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare v_id uuid;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  if coalesce(length(trim(p_title)), 0) not between 3 and 100 or coalesce(length(trim(p_body)), 0) not between 1 and 1000 then
    raise exception 'Invalid announcement';
  end if;
  insert into public.partner_announcements (title, body, "publishedBy")
  values (trim(p_title), trim(p_body), p_admin) returning id into v_id;
  insert into public.partner_inbox ("workerId", "eventKey", title, body)
  select id, 'announcement:' || v_id::text || ':' || id, trim(p_title), trim(p_body)
  from public.worker_profiles
  where "isApproved" = true and "approvalStatus" = 'APPROVED'
    and coalesce(("notificationPreferences"->>'promotions')::boolean, false);
  return v_id;
end;
$$;
revoke all on function public.partner_publish_announcement(uuid, text, text) from public, anon, authenticated;
grant execute on function public.partner_publish_announcement(uuid, text, text) to service_role;
