create table if not exists public.partner_kyc_cleanup (
  path text primary key,
  "queuedAt" timestamptz not null default now()
);
alter table public.partner_kyc_cleanup enable row level security;
revoke all on public.partner_kyc_cleanup from public, anon, authenticated;
grant select, delete on public.partner_kyc_cleanup to service_role;

create or replace function public.partner_queue_obsolete_kyc()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare v_path text;
begin
  foreach v_path in array array[old."governmentIdUrl", old."selfieUrl", old."addressProofUrl"] loop
    if v_path is not null and v_path <> '' and starts_with(v_path, old."workerId" || '/')
      and (tg_op = 'DELETE' or v_path not in (
        coalesce(new."governmentIdUrl", ''), coalesce(new."selfieUrl", ''), coalesce(new."addressProofUrl", '')
      )) then
      insert into public.partner_kyc_cleanup(path) values (v_path) on conflict do nothing;
    end if;
  end loop;
  return null;
end;
$$;
revoke all on function public.partner_queue_obsolete_kyc() from public, anon, authenticated;
drop trigger if exists partner_kyc_cleanup_queue on public.worker_kyc_documents;
create trigger partner_kyc_cleanup_queue after update or delete on public.worker_kyc_documents
for each row execute function public.partner_queue_obsolete_kyc();

-- Paths are generated uniquely by the upload endpoint and cannot be supplied by clients.
create or replace function public.partner_kyc_cleanup_candidates()
returns setof text language sql security definer set search_path = public, pg_temp as $$
  select q.path from public.partner_kyc_cleanup q where not exists (
    select 1 from public.worker_kyc_documents d where q.path in (d."governmentIdUrl", d."selfieUrl", d."addressProofUrl")
  ) order by q."queuedAt" limit 100;
$$;
revoke all on function public.partner_kyc_cleanup_candidates() from public, anon, authenticated;
grant execute on function public.partner_kyc_cleanup_candidates() to service_role;
