-- Codes belong to an assignment, not just a job. Preserve rate-limit counters.
create function public.partner_invalidate_released_otp()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old."workerId" is distinct from new."workerId" or
    (old.status is distinct from new.status and new.status::text = 'CANCELLED') then
    update public.worker_job_otp_secrets set
      "startOtpHash" = null, "completionOtpHash" = null,
      "startRequestedAt" = null, "completionRequestedAt" = null,
      "startAttemptCount" = 0, "completionAttemptCount" = 0
    where "jobId" = old.id;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_invalidate_released_otp() from public, anon, authenticated;
create trigger partner_invalidate_released_otp after update of status, "workerId" on public.jobs
for each row execute function public.partner_invalidate_released_otp();

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160052' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160052', '202612160053');
end;
$migration$;
