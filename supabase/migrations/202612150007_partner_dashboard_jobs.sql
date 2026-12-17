create or replace function public.partner_worker_earnings(p_worker_id text)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_local_now timestamp without time zone := timezone('Asia/Kolkata', now());
  v_today_start_utc timestamp without time zone := date_trunc('day', v_local_now) - interval '5 hours 30 minutes';
  v_week_start_utc timestamp without time zone := date_trunc('week', v_local_now) - interval '5 hours 30 minutes';
  v_total numeric;
  v_today numeric;
  v_week numeric;
  v_today_jobs integer;
begin
  select
    coalesce(sum(round(coalesce("finalPrice", "estimatedPrice", 0) * 0.8)) filter (
      where status::text = 'COMPLETED'
    ), 0),
    coalesce(sum(round(coalesce("finalPrice", "estimatedPrice", 0) * 0.8)) filter (
      where status::text = 'COMPLETED'
        and "completedAt" >= v_today_start_utc
        and "completedAt" < v_today_start_utc + interval '1 day'
    ), 0),
    coalesce(sum(round(coalesce("finalPrice", "estimatedPrice", 0) * 0.8)) filter (
      where status::text = 'COMPLETED'
        and "completedAt" >= v_week_start_utc
    ), 0),
    count(*) filter (
      where "scheduledAt" >= v_today_start_utc
        and "scheduledAt" < v_today_start_utc + interval '1 day'
        and status::text <> 'CANCELLED'
    )
  into v_total, v_today, v_week, v_today_jobs
  from public.jobs
  where "workerId" = p_worker_id;

  return jsonb_build_object(
    'todayEarnings', v_today,
    'weeklyEarnings', v_week,
    'totalEarnings', v_total,
    'todayJobs', v_today_jobs
  );
end;
$$;

revoke all on function public.partner_worker_earnings(text) from public, anon, authenticated;
grant execute on function public.partner_worker_earnings(text) to service_role;
