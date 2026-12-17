-- Outbox entries have polymorphic references. Remove them with their source,
-- including when an inbox is deleted by a cascading privacy purge.
create function public.partner_remove_push_source()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  delete from public.partner_push_outbox
    where "eventTable" = tg_table_name and "recordId" = to_jsonb(old)->>'id';
  return old;
end;
$$;
revoke all on function public.partner_remove_push_source() from public, anon, authenticated;
create trigger partner_remove_job_push after delete on public.jobs
for each row execute function public.partner_remove_push_source();
create trigger partner_remove_inbox_push after delete on public.partner_inbox
for each row execute function public.partner_remove_push_source();

-- Retire pre-existing orphan references without changing any live source.
delete from public.partner_push_outbox o
where (o."eventTable" = 'partner_inbox' and not exists
  (select 1 from public.partner_inbox i where i.id::text = o."recordId"))
  or (o."eventTable" = 'jobs' and not exists
  (select 1 from public.jobs j where j.id::text = o."recordId"));

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160061' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160061', '202612160062');
end;
$$;
