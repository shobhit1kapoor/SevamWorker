-- Snapshot encrypted bank destinations so retries never use a changed account.
alter table public.partner_payout_transfers add column "destinationType" text not null default 'UPI'
  check ("destinationType" in ('UPI','BANK'));
alter table public.partner_payout_transfers add column "bankCiphertext" text;
alter table public.partner_payout_transfers add column "bankIfsc" text;
alter table public.partner_payout_transfers add column "bankHolder" text;
alter table public.partner_payout_transfers add constraint partner_transfer_bank_snapshot
  check ("destinationType" <> 'BANK' or ("bankCiphertext" is not null and "bankIfsc" is not null and "bankHolder" is not null));

create or replace function public.partner_reserve_cashfree(p_admin uuid, p_job text, p_environment text, p_create boolean)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare e public.partner_job_earnings%rowtype; t public.partner_payout_transfers%rowtype;
  a public.worker_payout_accounts%rowtype; destination text;
begin
  if not exists (select 1 from public.partner_admins where "userId" = p_admin and role = 'SUPER_ADMIN') then
    raise exception 'Super admin required';
  end if;
  if p_environment not in ('sandbox','production') then raise exception 'Invalid environment'; end if;
  select * into e from public.partner_job_earnings where "jobId" = p_job for update;
  if not found or e."completedAt" is null or coalesce(e."workerAmount", 0) < 1 then raise exception 'Earning unavailable'; end if;
  select * into t from public.partner_payout_transfers where "jobId" = p_job and environment = p_environment;
  if found then return to_jsonb(t) || '{"created":false}'::jsonb; end if;
  if not p_create then raise exception 'Transfer not found'; end if;
  if exists (select 1 from public.partner_settlements where "jobId" = p_job) then raise exception 'Already settled'; end if;
  select * into a from public.worker_payout_accounts where "workerId" = e."workerId" and "isVerified" for update;
  if not found then raise exception 'Verified destination unavailable'; end if;
  if a.type = 'BANK' and a."bankCiphertext" is not null and a."bankReference" is not null
    and a.ifsc ~ '^[A-Z]{4}0[A-Z0-9]{6}$' then
    destination := 'BANK:' || a."bankReference"::text;
  elsif a.type = 'UPI' and a."upiId" ~ '^[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}$' then
    destination := a."upiId";
  else raise exception 'Verified destination unavailable'; end if;
  insert into public.partner_payout_transfers
    ("jobId","transferId","workerId",amount,vpa,environment,"requestedBy","destinationType","bankCiphertext","bankIfsc","bankHolder")
  values (p_job,'sf' || replace(gen_random_uuid()::text,'-',''),e."workerId",e."workerAmount",destination,
    p_environment,p_admin,a.type,case when a.type = 'BANK' then a."bankCiphertext" else null end,
    case when a.type = 'BANK' then a.ifsc else null end,case when a.type = 'BANK' then a."accountHolderName" else null end)
  returning * into t;
  return to_jsonb(t) || '{"created":true}'::jsonb;
end;
$$;
revoke all on function public.partner_reserve_cashfree(uuid,text,text,boolean) from public, anon, authenticated;
grant execute on function public.partner_reserve_cashfree(uuid,text,text,boolean) to service_role;

drop function public.partner_cashfree_reconcile_batch(text);
create function public.partner_cashfree_reconcile_batch(p_environment text)
returns table ("transferId" text, amount numeric, vpa text, "destinationType" text, "bankCiphertext" text, "bankIfsc" text)
language sql security definer set search_path = public, pg_temp as $$
  select t."transferId",t.amount,t.vpa,t."destinationType",t."bankCiphertext",t."bankIfsc"
  from public.partner_payout_transfers t where t.environment = p_environment and
    (t.status in ('RESERVED','PENDING') or (t.status = 'SUCCESS' and t."updatedAt" > now() - interval '30 days'))
  order by t."lastCheckedAt" nulls first,t."createdAt" limit 20;
$$;
revoke all on function public.partner_cashfree_reconcile_batch(text) from public, anon, authenticated;
grant execute on function public.partner_cashfree_reconcile_batch(text) to service_role;
