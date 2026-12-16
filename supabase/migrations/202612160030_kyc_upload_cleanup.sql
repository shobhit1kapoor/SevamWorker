-- Uploads are queued before storage writes. Allow in-flight attachments to finish.
create or replace function public.partner_kyc_cleanup_candidates()
returns setof text language sql security definer set search_path = public, pg_temp as $$
  select q.path from public.partner_kyc_cleanup q
  where q."queuedAt" < now() - interval '1 hour' and not exists (
    select 1 from public.worker_kyc_documents d where q.path in (d."governmentIdUrl", d."selfieUrl", d."addressProofUrl")
  ) order by q."queuedAt" limit 100;
$$;
grant insert on public.partner_kyc_cleanup to service_role;
