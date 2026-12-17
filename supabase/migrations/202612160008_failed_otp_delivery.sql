-- Only invalidate the exact code rejected by the SMS provider. Keep daily counts.
create or replace function public.partner_failed_otp_delivery(p_job_id text, p_kind text, p_code text)
returns void
language plpgsql
security definer
set search_path = public, extensions, pg_temp
as $$
begin
  if coalesce(p_code, '') !~ '^\d{6}$' then return; end if;
  if p_kind = 'START' then
    update public.worker_job_otp_secrets
    set "startOtpHash" = null, "startRequestedAt" = null
    where "jobId" = p_job_id and "startOtpHash" is not null
      and crypt(p_code, "startOtpHash") = "startOtpHash";
  elsif p_kind = 'COMPLETION' then
    update public.worker_job_otp_secrets
    set "completionOtpHash" = null, "completionRequestedAt" = null
    where "jobId" = p_job_id and "completionOtpHash" is not null
      and crypt(p_code, "completionOtpHash") = "completionOtpHash";
  end if;
end;
$$;
revoke all on function public.partner_failed_otp_delivery(text, text, text) from public, anon, authenticated;
grant execute on function public.partner_failed_otp_delivery(text, text, text) to service_role;
