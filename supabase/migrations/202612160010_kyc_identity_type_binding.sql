-- Metadata-only saves must not relabel an existing identity document.
do $migration$
declare
  v_function regprocedure := 'public.partner_save_kyc(text,text,text,text,text,timestamp without time zone)'::regprocedure;
  v_definition text;
  v_old text := '"idType" = coalesce(p_id_type, worker_kyc_documents."idType"),';
  v_new text := '"idType" = case when p_document_type = ''id'' then coalesce(p_id_type, worker_kyc_documents."idType") else worker_kyc_documents."idType" end,';
begin
  select pg_get_functiondef(v_function) into v_definition;
  if position(v_new in v_definition) > 0 then return; end if;
  if position(v_old in v_definition) = 0 then raise exception 'Cannot locate KYC identity type update'; end if;
  execute replace(v_definition, v_old, v_new);
end;
$migration$;
