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
begin
  select
    coalesce(sum(round(coalesce("finalPrice", "estimatedPrice", 0) * 0.8)), 0),
    coalesce(sum(round(coalesce("finalPrice", "estimatedPrice", 0) * 0.8)) filter (
      where "completedAt" >= v_today_start_utc
        and "completedAt" < v_today_start_utc + interval '1 day'
    ), 0),
    coalesce(sum(round(coalesce("finalPrice", "estimatedPrice", 0) * 0.8)) filter (
      where "completedAt" >= v_week_start_utc
    ), 0)
  into v_total, v_today, v_week
  from public.jobs
  where "workerId" = p_worker_id
    and status::text = 'COMPLETED';

  return jsonb_build_object(
    'todayEarnings', v_today,
    'weeklyEarnings', v_week,
    'totalEarnings', v_total
  );
end;
$$;

revoke all on function public.partner_worker_earnings(text) from public, anon, authenticated;
grant execute on function public.partner_worker_earnings(text) to service_role;
