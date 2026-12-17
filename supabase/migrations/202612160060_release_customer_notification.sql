-- The customer web inbox shares public.notifications. Do not rely on a push token.
create function public.partner_notify_customer_release()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare customer_id text;
begin
  select "customerId" into strict customer_id from public.jobs where id = new."jobId";
  insert into public.notifications(id,"userId","jobId",title,body,"isRead","createdAt")
    values (gen_random_uuid()::text,customer_id,new."jobId",'Finding a new partner',
      'Your assigned partner could not complete this booking. We are looking for another partner.',false,now() at time zone 'UTC');
  return new;
end;
$$;
revoke all on function public.partner_notify_customer_release() from public, anon, authenticated;
create trigger partner_notify_customer_release after insert on public.partner_worker_releases
for each row execute function public.partner_notify_customer_release();

do $$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160059' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  execute replace(definition, '202612160059', '202612160060');
end;
$$;
