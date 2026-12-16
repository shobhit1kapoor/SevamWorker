create table if not exists public.partner_inbox (
  id uuid primary key default gen_random_uuid(),
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  "eventKey" text not null unique,
  title text not null,
  body text not null,
  "createdAt" timestamptz not null default now(),
  "readAt" timestamptz
);
create index if not exists partner_inbox_worker_idx on public.partner_inbox ("workerId", "createdAt" desc);
alter table public.partner_inbox enable row level security;
revoke all on public.partner_inbox from public, anon, authenticated;
grant all on public.partner_inbox to service_role;

create or replace function public.partner_inbox_review_event()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if coalesce((new."notificationPreferences"->>'accountUpdates')::boolean, true)
    and new."approvalStatus" is distinct from old."approvalStatus"
    and new."approvalStatus" in ('APPROVED', 'REJECTED') then
    insert into public.partner_inbox ("workerId", "eventKey", title, body)
    values (new.id, 'review:' || gen_random_uuid()::text,
      case when new."approvalStatus" = 'APPROVED' then 'Profile approved' else 'Profile needs attention' end,
      case when new."approvalStatus" = 'APPROVED' then 'You can now go online to receive jobs.'
        else 'Review your KYC details and resubmit your application.' end);
  end if;
  return new;
end;
$$;
revoke all on function public.partner_inbox_review_event() from public, anon, authenticated;
drop trigger if exists partner_inbox_review on public.worker_profiles;
create trigger partner_inbox_review after update of "approvalStatus" on public.worker_profiles
for each row execute function public.partner_inbox_review_event();

create or replace function public.partner_inbox_job_event()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if new."workerId" is not null
    and coalesce((select ("notificationPreferences"->>'earnings')::boolean from public.worker_profiles where id = new."workerId"), true)
    and new.status::text = 'COMPLETED'
    and old.status::text is distinct from new.status::text then
    insert into public.partner_inbox ("workerId", "eventKey", title, body)
    values (new."workerId", 'completed:' || new.id, 'Job completed',
      'Your job is complete. View your earnings for details.')
    on conflict ("eventKey") do nothing;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_inbox_job_event() from public, anon, authenticated;
drop trigger if exists partner_inbox_job on public.jobs;
create trigger partner_inbox_job after update of status on public.jobs
for each row execute function public.partner_inbox_job_event();

create or replace function public.partner_inbox_progress_event()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if coalesce((select ("notificationPreferences"->>'jobUpdates')::boolean from public.worker_profiles where id = new."workerId"), true)
    and new."workerStatus"::text is distinct from old."workerStatus"::text
    and new."workerStatus"::text in ('ON_THE_WAY', 'ARRIVED', 'STARTED') then
    insert into public.partner_inbox ("workerId", "eventKey", title, body)
    values (new."workerId", 'progress:' || new."jobId" || ':' || new."workerStatus"::text,
      case new."workerStatus"::text when 'ON_THE_WAY' then 'On the way'
        when 'ARRIVED' then 'Arrival recorded' else 'Job started' end,
      'Your job status has been updated. View your active jobs for details.')
    on conflict ("eventKey") do nothing;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_inbox_progress_event() from public, anon, authenticated;
drop trigger if exists partner_inbox_progress on public.booking_assignments;
create trigger partner_inbox_progress after update of "workerStatus" on public.booking_assignments
for each row execute function public.partner_inbox_progress_event();
