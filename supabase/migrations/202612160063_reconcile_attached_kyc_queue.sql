-- A successful upload can leave its cleanup intent behind if the final queue
-- delete fails. Remove only the intent, never the attached storage object.
create function public.partner_clear_attached_kyc_queue()
returns integer language plpgsql security definer set search_path = public, pg_temp as $$
declare removed integer;
begin
  delete from public.partner_kyc_cleanup q
  where q."queuedAt" < now() - interval '1 hour' and exists (
    select 1 from public.worker_kyc_documents d
    where q.path in (d."governmentIdUrl", d."selfieUrl", d."addressProofUrl")
  );
  get diagnostics removed = row_count;
  return removed;
end;
$$;
revoke all on function public.partner_clear_attached_kyc_queue() from public, anon, authenticated;
grant execute on function public.partner_clear_attached_kyc_queue() to service_role;

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160062' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160062', '202612160063');
end;
$$;
