-- Reservations and settlements lock the earning first. Reconciliation must
-- take the same locks in the same order to avoid deadlocks with reservations.
create or replace function public.partner_apply_cashfree_status(p_transfer text, p_status text, p_amount numeric, p_vpa text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare t public.partner_payout_transfers%rowtype; v_job text;
begin
  select "jobId" into v_job from public.partner_payout_transfers where "transferId" = p_transfer;
  if not found then raise exception 'Transfer mismatch'; end if;
  perform 1 from public.partner_job_earnings where "jobId" = v_job for update;
  if not found then raise exception 'Earning unavailable'; end if;
  select * into t from public.partner_payout_transfers where "transferId" = p_transfer for update;
  if not found or t.amount is distinct from p_amount or lower(t.vpa) is distinct from lower(p_vpa) then raise exception 'Transfer mismatch'; end if;
  if p_status is null or p_status not in ('PENDING', 'SUCCESS', 'FAILED', 'REVERSED') then raise exception 'Invalid status'; end if;
  if t.status = p_status then return; end if;
  if t.status in ('FAILED', 'REVERSED') or (t.status = 'SUCCESS' and p_status <> 'REVERSED') then raise exception 'Invalid transfer transition'; end if;
  if p_status = 'SUCCESS' and t.environment = 'production' then
    perform public.partner_record_settlement_internal(t."jobId", 'Cashfree ' || t.environment, t."transferId", t.amount);
  end if;
  update public.partner_payout_transfers set status = p_status, "updatedAt" = now() where "transferId" = t."transferId";
end;
$$;
revoke all on function public.partner_apply_cashfree_status(text,text,numeric,text) from public, anon, authenticated;
grant execute on function public.partner_apply_cashfree_status(text,text,numeric,text) to service_role;
