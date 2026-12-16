alter table public.worker_profiles
  add column if not exists "notificationPreferences" jsonb not null default
    '{"jobRequests":true,"jobUpdates":true,"earnings":true,"accountUpdates":true,"promotions":false}'::jsonb;

update public.worker_profiles
set "notificationPreferences" = '{"jobRequests":true,"jobUpdates":true,"earnings":true,"accountUpdates":true,"promotions":false}'::jsonb
where "notificationPreferences" is null
   or jsonb_typeof("notificationPreferences") <> 'object';
