\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create table public.worker_profiles (id text primary key, "userId" text);
create table public.partner_admins ("userId" uuid primary key);
create table public.partner_support_tickets (
  id uuid primary key, "workerId" text, status text, "updatedAt" timestamptz
);
\ir ../migrations/202612160004_partner_support_threads.sql
insert into public.worker_profiles values ('w1', '00000000-0000-0000-0000-000000000001'), ('w2', '00000000-0000-0000-0000-000000000002');
insert into public.partner_admins values ('00000000-0000-0000-0000-000000000003');
insert into public.partner_support_tickets values ('00000000-0000-0000-0000-000000000010', 'w1', 'OPEN', now());
select public.partner_support_reply('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000010', 'Help');
do $$
begin
  begin
    perform public.partner_support_reply('00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000010', 'Intrusion');
    raise exception 'Unexpected access';
  exception when raise_exception then if sqlerrm <> 'Ticket not found' then raise; end if; end;
  begin
    perform public.partner_support_reply('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000010', 'Close', 'CLOSED');
    raise exception 'Unexpected status change';
  exception when raise_exception then if sqlerrm <> 'Invalid ticket status change' then raise; end if; end;
end;
$$;
select public.partner_support_reply('00000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000010', 'Resolved', 'CLOSED', true);
do $$
begin
  if (select count(*) from public.partner_support_messages where sender = 'SUPPORT') <> 1
    or (select status from public.partner_support_tickets limit 1) <> 'CLOSED' then raise exception 'Admin reply failed'; end if;
  if has_function_privilege('authenticated', 'public.partner_support_reply(uuid,uuid,text,text,boolean)', 'EXECUTE') then
    raise exception 'Privileged function exposed';
  end if;
end;
$$;
rollback;
