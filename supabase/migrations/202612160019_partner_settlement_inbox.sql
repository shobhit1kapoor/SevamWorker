-- Notify only after a verified settlement has been recorded, not merely on job completion.
create or replace function public.partner_inbox_settlement_event()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if coalesce((select ("notificationPreferences"->>'earnings')::boolean
    from public.worker_profiles where id = new."workerId"), true) then
    insert into public.partner_inbox ("workerId", "eventKey", title, body)
    values (new."workerId", 'settlement:' || new.id::text, 'Payout recorded',
      'A verified payout has been recorded. View earnings for details.')
    on conflict ("eventKey") do nothing;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_inbox_settlement_event() from public, anon, authenticated;
drop trigger if exists partner_inbox_settlement on public.partner_settlements;
create trigger partner_inbox_settlement after insert on public.partner_settlements
for each row execute function public.partner_inbox_settlement_event();
