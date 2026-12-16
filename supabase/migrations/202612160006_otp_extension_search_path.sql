-- Supabase commonly installs pgcrypto in extensions rather than public.
alter function public.partner_issue_customer_job_otp(text, text, text, text)
  set search_path = public, extensions, pg_temp;
alter function public.partner_worker_job_action(text, text, text, text)
  set search_path = public, extensions, pg_temp;
