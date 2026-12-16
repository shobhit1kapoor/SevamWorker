-- Repair the quoted camelCase field in previously deployed review functions.
do $migration$
declare
  v_definition text;
begin
  select pg_get_functiondef('public.partner_admin_review_worker(uuid,text,text,text)'::regprocedure)
    into v_definition;
  if position('v_worker.primarycategory' in lower(v_definition)) > 0 then
    execute replace(v_definition, 'v_worker.primaryCategory', 'v_worker."primaryCategory"');
  end if;
end;
$migration$;
