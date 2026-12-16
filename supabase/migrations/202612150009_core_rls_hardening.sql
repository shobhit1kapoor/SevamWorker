do $$
declare
  v_table text;
begin
  foreach v_table in array array[
    'users',
    'worker_profiles',
    'worker_services',
    'worker_payout_accounts',
    'worker_kyc_documents',
    'worker_job_rejections',
    'jobs',
    'booking_assignments',
    'booking_events',
    'customer_profiles',
    'customer_addresses',
    'customer_wallets',
    'job_disputes',
    'job_reviews',
    'notifications',
    'otp_verifications',
    'payment_refunds',
    'payments',
    'saved_payment_methods',
    'support_ticket_messages',
    'support_tickets',
    'wallet_transactions'
  ] loop
    if to_regclass(format('public.%I', v_table)) is not null then
      execute format('alter table public.%I enable row level security', v_table);
    end if;
  end loop;
end $$;

drop policy if exists "Users can read their own record" on public.users;
create policy "Users can read their own record"
on public.users for select to authenticated
using (id = auth.uid()::text);
drop policy if exists "Restrict users to their own record" on public.users;
create policy "Restrict users to their own record"
on public.users as restrictive for select to anon, authenticated
using (id = auth.uid()::text);

drop policy if exists "Workers can read their own profile" on public.worker_profiles;
create policy "Workers can read their own profile"
on public.worker_profiles for select to authenticated
using ("userId" = auth.uid()::text);
drop policy if exists "Restrict worker profiles to owner" on public.worker_profiles;
create policy "Restrict worker profiles to owner"
on public.worker_profiles as restrictive for select to anon, authenticated
using ("userId" = auth.uid()::text);

drop policy if exists "Customers can read their own jobs" on public.jobs;
create policy "Customers can read their own jobs"
on public.jobs for select to authenticated
using ("customerId" = auth.uid()::text);

drop policy if exists "Workers can read assigned jobs" on public.jobs;
create policy "Workers can read assigned jobs"
on public.jobs for select to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);
drop policy if exists "Restrict jobs to participants" on public.jobs;
create policy "Restrict jobs to participants"
on public.jobs as restrictive for select to anon, authenticated
using (
  "customerId" = auth.uid()::text
  or "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
);

drop policy if exists "Job participants can read assignments" on public.booking_assignments;
create policy "Job participants can read assignments"
on public.booking_assignments for select to authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
  or exists (
    select 1 from public.jobs
    where jobs.id = booking_assignments."jobId"
      and jobs."customerId" = auth.uid()::text
  )
);
drop policy if exists "Restrict assignments to participants" on public.booking_assignments;
create policy "Restrict assignments to participants"
on public.booking_assignments as restrictive for select to anon, authenticated
using (
  "workerId" in (
    select id from public.worker_profiles where "userId" = auth.uid()::text
  )
  or exists (
    select 1 from public.jobs
    where jobs.id = booking_assignments."jobId"
      and jobs."customerId" = auth.uid()::text
  )
);

do $$
declare
  v_table text;
begin
  foreach v_table in array array['users', 'worker_profiles', 'jobs', 'booking_assignments'] loop
    execute format('drop policy if exists "Deny direct inserts" on public.%I', v_table);
    execute format('create policy "Deny direct inserts" on public.%I as restrictive for insert to anon, authenticated with check (false)', v_table);
    execute format('drop policy if exists "Deny direct updates" on public.%I', v_table);
    execute format('create policy "Deny direct updates" on public.%I as restrictive for update to anon, authenticated using (false) with check (false)', v_table);
    execute format('drop policy if exists "Deny direct deletes" on public.%I', v_table);
    execute format('create policy "Deny direct deletes" on public.%I as restrictive for delete to anon, authenticated using (false)', v_table);
  end loop;
end $$;

do $$
declare
  v_table text;
begin
  foreach v_table in array array[
    'worker_services',
    'worker_payout_accounts',
    'worker_kyc_documents',
    'worker_job_rejections'
  ] loop
    execute format('drop policy if exists "Restrict worker rows to owner" on public.%I', v_table);
    execute format(
      'create policy "Restrict worker rows to owner" on public.%I as restrictive for select to anon, authenticated using ("workerId" in (select id from public.worker_profiles where "userId" = auth.uid()::text))',
      v_table
    );
    execute format('drop policy if exists "Deny direct inserts" on public.%I', v_table);
    execute format('create policy "Deny direct inserts" on public.%I as restrictive for insert to anon, authenticated with check (false)', v_table);
    execute format('drop policy if exists "Deny direct updates" on public.%I', v_table);
    execute format('create policy "Deny direct updates" on public.%I as restrictive for update to anon, authenticated using (false) with check (false)', v_table);
    execute format('drop policy if exists "Deny direct deletes" on public.%I', v_table);
    execute format('create policy "Deny direct deletes" on public.%I as restrictive for delete to anon, authenticated using (false)', v_table);
  end loop;
end $$;

do $$
declare
  v_table text;
begin
  foreach v_table in array array[
    'booking_events',
    'customer_profiles',
    'customer_addresses',
    'customer_wallets',
    'job_disputes',
    'job_reviews',
    'notifications',
    'otp_verifications',
    'payment_refunds',
    'payments',
    'saved_payment_methods',
    'support_ticket_messages',
    'support_tickets',
    'wallet_transactions'
  ] loop
    if to_regclass(format('public.%I', v_table)) is not null then
      execute format('drop policy if exists "Require trusted API access" on public.%I', v_table);
      execute format(
        'create policy "Require trusted API access" on public.%I as restrictive for all to anon, authenticated using (false) with check (false)',
        v_table
      );
    end if;
  end loop;
end $$;

do $$
begin
  if to_regclass('public.service_categories') is not null then
    execute 'alter table public.service_categories enable row level security';
    execute 'drop policy if exists "Service catalog is readable" on public.service_categories';
    execute 'create policy "Service catalog is readable" on public.service_categories for select to anon, authenticated using (true)';
    execute 'drop policy if exists "Service catalog writes are server-only" on public.service_categories';
    execute 'create policy "Service catalog writes are server-only" on public.service_categories as restrictive for insert to anon, authenticated with check (false)';
    execute 'drop policy if exists "Service catalog updates are server-only" on public.service_categories';
    execute 'create policy "Service catalog updates are server-only" on public.service_categories as restrictive for update to anon, authenticated using (false) with check (false)';
    execute 'drop policy if exists "Service catalog deletes are server-only" on public.service_categories';
    execute 'create policy "Service catalog deletes are server-only" on public.service_categories as restrictive for delete to anon, authenticated using (false)';
  end if;
  if to_regclass('public.services') is not null then
    execute 'alter table public.services enable row level security';
    execute 'drop policy if exists "Service catalog is readable" on public.services';
    execute 'create policy "Service catalog is readable" on public.services for select to anon, authenticated using (true)';
    execute 'drop policy if exists "Service catalog writes are server-only" on public.services';
    execute 'create policy "Service catalog writes are server-only" on public.services as restrictive for insert to anon, authenticated with check (false)';
    execute 'drop policy if exists "Service catalog updates are server-only" on public.services';
    execute 'create policy "Service catalog updates are server-only" on public.services as restrictive for update to anon, authenticated using (false) with check (false)';
    execute 'drop policy if exists "Service catalog deletes are server-only" on public.services';
    execute 'create policy "Service catalog deletes are server-only" on public.services as restrictive for delete to anon, authenticated using (false)';
  end if;
end $$;
