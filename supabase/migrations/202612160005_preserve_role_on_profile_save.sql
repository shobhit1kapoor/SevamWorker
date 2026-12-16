-- Replace the deployed function without changing its signature or privileges.
-- Account roles belong to the shared account, not to the partner profile.
do $migration$
declare
  v_function regprocedure := 'public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text)'::regprocedure;
  v_definition text;
  v_assignment text := '"userType" = ''WORKER'',';
begin
  select pg_get_functiondef(v_function) into v_definition;
  if position(v_assignment in v_definition) > 0 then
    execute replace(v_definition, v_assignment, '');
  end if;
end;
$migration$;
