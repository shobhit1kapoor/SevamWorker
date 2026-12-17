create table public.partner_push_outbox (
  id uuid primary key default gen_random_uuid(),
  "eventTable" text not null check ("eventTable" in ('jobs', 'partner_inbox')),
  "recordId" text not null,
  attempts integer not null default 0,
  "availableAt" timestamptz not null default now(),
  "leaseId" uuid,
  "leaseUntil" timestamptz,
  "completedAt" timestamptz,
  "deadAt" timestamptz,
  unique ("eventTable", "recordId")
);
alter table public.partner_push_outbox enable row level security;
revoke all on public.partner_push_outbox from public, anon, authenticated;
grant select on public.partner_push_outbox to service_role;
create index partner_push_outbox_ready on public.partner_push_outbox ("availableAt")
  where "completedAt" is null and "deadAt" is null;

create function public.partner_enqueue_push()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if tg_table_name = 'jobs' and (to_jsonb(new)->>'status' <> 'PENDING' or to_jsonb(new)->>'workerId' is not null) then
    return new;
  end if;
  insert into public.partner_push_outbox ("eventTable", "recordId")
  values (tg_table_name, to_jsonb(new)->>'id') on conflict ("eventTable", "recordId") do nothing;
  return new;
end;
$$;
create trigger partner_enqueue_job_push after insert on public.jobs
for each row execute function public.partner_enqueue_push();
create trigger partner_enqueue_inbox_push after insert on public.partner_inbox
for each row execute function public.partner_enqueue_push();

create function public.partner_claim_push()
returns setof public.partner_push_outbox language sql security definer set search_path = public, pg_temp as $$
  update public.partner_push_outbox set "leaseId" = gen_random_uuid(), "leaseUntil" = now() + interval '10 minutes',
    attempts = attempts + 1
  where id in (
    select id from public.partner_push_outbox where "completedAt" is null and "deadAt" is null
      and "availableAt" <= now() and ("leaseUntil" is null or "leaseUntil" < now())
    order by "availableAt", id for update skip locked limit 5
  ) returning *;
$$;
create function public.partner_finish_push(p_id uuid, p_lease uuid, p_success boolean)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
begin
  update public.partner_push_outbox set
    "completedAt" = case when p_success then now() else null end,
    "deadAt" = case when not p_success and attempts >= 8 then now() else null end,
    "availableAt" = now() + make_interval(secs => least(3600, 30 * power(2, least(attempts, 7))::integer)),
    "leaseId" = null, "leaseUntil" = null
  where id = p_id and "leaseId" = p_lease and "completedAt" is null and "deadAt" is null;
  return found;
end;
$$;
revoke all on function public.partner_enqueue_push(), public.partner_claim_push(),
  public.partner_finish_push(uuid,uuid,boolean) from public, anon, authenticated;
grant execute on function public.partner_claim_push(), public.partner_finish_push(uuid,uuid,boolean) to service_role;
