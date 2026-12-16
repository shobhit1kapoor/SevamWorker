-- Record the notice version acknowledged for each KYC upload attempt.
create table if not exists public.partner_kyc_notice_acknowledgements (
  id uuid primary key default gen_random_uuid(),
  "workerId" text not null references public.worker_profiles(id) on delete cascade,
  "noticeVersion" text not null,
  "documentType" text not null check ("documentType" in ('id', 'selfie', 'address')),
  "acknowledgedAt" timestamptz not null default now()
);
alter table public.partner_kyc_notice_acknowledgements enable row level security;
revoke all on public.partner_kyc_notice_acknowledgements from anon, authenticated;
grant insert on public.partner_kyc_notice_acknowledgements to service_role;
create index if not exists partner_kyc_notice_worker_idx
  on public.partner_kyc_notice_acknowledgements ("workerId", "acknowledgedAt");

-- Partner closure retains financial records but removes KYC-related personal data.
create or replace function public.partner_clear_kyc_notice_on_purge()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old."purgedAt" is null and new."purgedAt" is not null then
    delete from public.partner_kyc_notice_acknowledgements where "workerId" = new."workerId";
  end if;
  return new;
end;
$$;
revoke all on function public.partner_clear_kyc_notice_on_purge() from public, anon, authenticated;
drop trigger if exists partner_clear_kyc_notice_on_purge on public.partner_closure_requests;
create trigger partner_clear_kyc_notice_on_purge after update of "purgedAt" on public.partner_closure_requests
  for each row execute function public.partner_clear_kyc_notice_on_purge();
