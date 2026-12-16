-- A job can return to the pool after its original notification was delivered.
create function public.partner_requeue_job_push()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old.status::text = 'ACCEPTED' and new.status::text = 'PENDING' and new."workerId" is null then
    insert into public.partner_push_outbox ("eventTable", "recordId")
      values ('jobs', new.id)
    on conflict ("eventTable", "recordId") do update set
      attempts = 0, "availableAt" = now(), "leaseId" = null, "leaseUntil" = null,
      "completedAt" = null, "deadAt" = null;
  end if;
  return new;
end;
$$;
revoke all on function public.partner_requeue_job_push() from public, anon, authenticated;
create trigger partner_requeue_job_push after update of status on public.jobs
for each row execute function public.partner_requeue_job_push();

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160051' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160051', '202612160052');
end;
$migration$;
