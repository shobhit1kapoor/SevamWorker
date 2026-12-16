\set ON_ERROR_STOP on
-- Run only in a disposable PostgreSQL database as a superuser.
begin;
create role anon;
create role authenticated;
create role service_role;
create table public.worker_profiles (id text primary key, "approvalStatus" text);
create table public.worker_kyc_documents (
  "workerId" text primary key, "idType" text, status text, "governmentIdUrl" text,
  "selfieUrl" text, "addressProofUrl" text, "submittedAt" timestamp, "updatedAt" timestamp
);
\ir ../migrations/202612160001_lock_reviewed_kyc.sql
\ir ../migrations/202612160010_kyc_identity_type_binding.sql
insert into public.worker_profiles values ('w1', 'NOT_SUBMITTED');
select public.partner_save_kyc('w1', 'PAN', null, 'id', 'w1/id/first.jpg');
select public.partner_save_kyc('w1', 'Aadhaar', 'SUBMITTED', null, null);
select public.partner_save_kyc('w1', 'Aadhaar', null, 'selfie', 'w1/selfie/first.jpg');
do $$
begin
  if (select "idType" from public.worker_kyc_documents where "workerId" = 'w1') <> 'PAN' then
    raise exception 'Metadata or selfie relabeled the identity document';
  end if;
end;
$$;
update public.worker_profiles set "approvalStatus" = 'UNDER_REVIEW' where id = 'w1';
do $$
begin
  begin
    perform public.partner_save_kyc('w1', 'PAN', null, 'id', 'w1/id/replacement.jpg');
    raise exception 'Unexpected replacement';
  exception when raise_exception then
    if sqlerrm <> 'KYC documents are locked during and after approval' then raise; end if;
  end;
  if (select "governmentIdUrl" from public.worker_kyc_documents where "workerId" = 'w1') <> 'w1/id/first.jpg' then
    raise exception 'Original document changed';
  end if;
end;
$$;
update public.worker_profiles set "approvalStatus" = 'APPROVED' where id = 'w1';
do $$
begin
  begin
    perform public.partner_save_kyc('w1', 'PAN', null, 'selfie', 'w1/selfie/new.jpg');
    raise exception 'Unexpected approved replacement';
  exception when raise_exception then
    if sqlerrm <> 'KYC documents are locked during and after approval' then raise; end if;
  end;
end;
$$;
update public.worker_profiles set "approvalStatus" = 'REJECTED' where id = 'w1';
select public.partner_save_kyc('w1', 'PAN', null, 'id', 'w1/id/corrected.jpg');
rollback;
