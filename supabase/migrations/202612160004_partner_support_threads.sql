create table if not exists public.partner_support_messages (
  id uuid primary key default gen_random_uuid(),
  "ticketId" uuid not null references public.partner_support_tickets(id) on delete cascade,
  sender text not null check (sender in ('WORKER', 'SUPPORT')),
  body text not null check (length(body) between 1 and 4000),
  "createdAt" timestamptz not null default now()
);
create index if not exists partner_support_messages_ticket_idx
  on public.partner_support_messages ("ticketId", "createdAt", id);
alter table public.partner_support_messages enable row level security;
revoke all on public.partner_support_messages from public, anon, authenticated;
grant all on public.partner_support_messages to service_role;

create or replace function public.partner_support_reply(
  p_actor uuid, p_ticket uuid, p_body text, p_status text default null, p_as_admin boolean default false
)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_ticket public.partner_support_tickets%rowtype;
  v_admin boolean;
begin
  if char_length(trim(coalesce(p_body, ''))) not between 1 and 4000 then
    raise exception 'Reply must be between 1 and 4000 characters';
  end if;
  select * into v_ticket from public.partner_support_tickets where id = p_ticket for update;
  if not found then raise exception 'Ticket not found'; end if;
  select p_as_admin and exists(select 1 from public.partner_admins where "userId" = p_actor) into v_admin;
  if p_as_admin and not v_admin then raise exception 'Admin access required'; end if;
  if not v_admin and not exists (
    select 1 from public.worker_profiles where id = v_ticket."workerId" and "userId" = p_actor::text
  ) then raise exception 'Ticket not found'; end if;
  if p_status is not null and (not v_admin or p_status not in ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')) then
    raise exception 'Invalid ticket status change';
  end if;
  if v_ticket.status = 'CLOSED' and not v_admin then raise exception 'Ticket is closed'; end if;
  insert into public.partner_support_messages ("ticketId", sender, body)
  values (p_ticket, case when v_admin then 'SUPPORT' else 'WORKER' end, trim(p_body));
  update public.partner_support_tickets set status = coalesce(p_status, status), "updatedAt" = now()
  where id = p_ticket;
end;
$$;
revoke all on function public.partner_support_reply(uuid, uuid, text, text, boolean) from public, anon, authenticated;
grant execute on function public.partner_support_reply(uuid, uuid, text, text, boolean) to service_role;
