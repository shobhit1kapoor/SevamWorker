create or replace function public.partner_inbox_support_event()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_worker text;
begin
  if new.sender <> 'SUPPORT' then return new; end if;
  select t."workerId" into v_worker from public.partner_support_tickets t
    join public.worker_profiles w on w.id = t."workerId"
    where t.id = new."ticketId" and coalesce((w."notificationPreferences"->>'accountUpdates')::boolean, true);
  if v_worker is not null then
    insert into public.partner_inbox ("workerId", "eventKey", title, body)
    values (v_worker, 'support:' || new.id::text, 'Support replied',
      'A support reply is available. Open your support tickets to read it.')
    on conflict ("eventKey") do nothing;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_inbox_support_event() from public, anon, authenticated;
drop trigger if exists partner_inbox_support on public.partner_support_messages;
create trigger partner_inbox_support after insert on public.partner_support_messages
for each row execute function public.partner_inbox_support_event();
