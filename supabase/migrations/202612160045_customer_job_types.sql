-- The customer Prisma schema must be updated and regenerated with these values
-- before its booking UI enables the corresponding partner categories.
alter type public."JobType" add value if not exists 'COOKING';
alter type public."JobType" add value if not exists 'LABOUR';
alter type public."JobType" add value if not exists 'GROOMING';
alter type public."JobType" add value if not exists 'PEST_CONTROL';

do $migration$
declare definition text;
begin
  select pg_get_functiondef('public.partner_readiness_report()'::regprocedure) into definition;
  if position('202612160044' in definition) = 0 then raise exception 'Readiness version missing'; end if;
  definition := replace(definition, '202612160044', '202612160045');
  definition := replace(definition, '''accountSuspensionGuard'',',
    '''customerJobTypes'', (select count(*) = 4 from pg_enum where enumtypid = ''public."JobType"''::regtype
      and enumlabel in (''COOKING'', ''LABOUR'', ''GROOMING'', ''PEST_CONTROL'')), ''accountSuspensionGuard'',');
  if position('customerJobTypes' in definition) = 0 then raise exception 'Job type readiness check missing'; end if;
  execute definition;
end;
$migration$;
