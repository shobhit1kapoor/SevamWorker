-- Push dispatch checks rejected workers by job, not by worker.
create index if not exists partner_rejections_job_worker_idx
  on public.worker_job_rejections ("jobId", "workerId");
