create or replace function public.partner_save_kyc(
  p_worker_id text,
  p_id_type text default null,
  p_status text default null,
  p_document_type text default null,
  p_object_path text default null,
  p_submitted_at timestamp without time zone default null
)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_approval text;
begin
  if p_document_type is not null and p_document_type not in ('id', 'selfie', 'address') then
    raise exception using message = 'Unsupported KYC document type';
  end if;
  if p_document_type is not null and coalesce(p_object_path, '') = '' then
    raise exception using message = 'KYC document path is required';
  end if;
  select "approvalStatus" into v_approval from public.worker_profiles where id = p_worker_id for update;
  if not found then raise exception using message = 'Worker not found'; end if;
  if p_document_type is not null and v_approval in ('UNDER_REVIEW', 'APPROVED') then
    raise exception using message = 'KYC documents are locked during and after approval';
  end if;

  insert into public.worker_kyc_documents (
    "workerId", "idType", status, "governmentIdUrl", "selfieUrl", "addressProofUrl", "submittedAt", "updatedAt"
  ) values (
    p_worker_id, coalesce(p_id_type, 'Aadhaar'), coalesce(p_status, 'NOT_STARTED'),
    case when p_document_type = 'id' then p_object_path end,
    case when p_document_type = 'selfie' then p_object_path end,
    case when p_document_type = 'address' then p_object_path end,
    p_submitted_at, now() at time zone 'utc'
  )
  on conflict ("workerId") do update set
    "idType" = coalesce(p_id_type, worker_kyc_documents."idType"),
    status = coalesce(p_status, worker_kyc_documents.status),
    "governmentIdUrl" = case when p_document_type = 'id' then p_object_path else worker_kyc_documents."governmentIdUrl" end,
    "selfieUrl" = case when p_document_type = 'selfie' then p_object_path else worker_kyc_documents."selfieUrl" end,
    "addressProofUrl" = case when p_document_type = 'address' then p_object_path else worker_kyc_documents."addressProofUrl" end,
    "submittedAt" = coalesce(p_submitted_at, worker_kyc_documents."submittedAt"),
    "updatedAt" = now() at time zone 'utc';
end;
$$;
revoke all on function public.partner_save_kyc(text, text, text, text, text, timestamp without time zone) from public, anon, authenticated;
grant execute on function public.partner_save_kyc(text, text, text, text, text, timestamp without time zone) to service_role;
