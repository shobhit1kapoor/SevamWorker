-- Guard the atomic save after it locks the worker row, before any related writes.
do $migration$
declare
  v_function regprocedure := 'public.partner_update_profile_atomic(text,text,text,text,text[],text,boolean,text,text,text,text,jsonb,text,text,text,jsonb,timestamp without time zone,timestamp without time zone,boolean,text,timestamp without time zone,boolean,text)'::regprocedure;
  v_definition text;
  v_anchor text := 'if p_category is not null and p_category <> '''' and p_category not in (';
  v_guard text := 'if exists (select 1 from public.worker_profiles where id = p_worker_id and "approvalStatus" = ''UNDER_REVIEW'') then
    raise exception using message = ''Profile is locked during admin review'';
  end if;

  ';
begin
  select pg_get_functiondef(v_function) into v_definition;
  if position(v_guard in v_definition) > 0 then return; end if;
  if position(v_anchor in v_definition) = 0 then
    raise exception 'Cannot locate partner profile validation boundary';
  end if;
  execute replace(v_definition, v_anchor, v_guard || v_anchor);
end;
$migration$;
