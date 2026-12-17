-- Read-only metadata report. Run against a staging copy before migrations.
with required(table_name, column_name, expected_type) as (values
  ('users','id','text'), ('users','phone','text'), ('users','userType','USER-DEFINED'),
  ('worker_profiles','id','text'), ('worker_profiles','userId','text'),
  ('worker_profiles','skills','ARRAY'), ('worker_profiles','isOnline','boolean'),
  ('worker_profiles','isApproved','boolean'), ('jobs','id','text'),
  ('jobs','customerId','text'), ('jobs','workerId','text'), ('jobs','type','USER-DEFINED'),
  ('jobs','status','USER-DEFINED'), ('booking_assignments','id','text'),
  ('booking_assignments','jobId','text'), ('booking_assignments','workerId','text'),
  ('services','id','text'), ('service_categories','id','text')
)
select r.table_name, r.column_name, r.expected_type, c.data_type as actual_type,
  case when c.column_name is null then 'MISSING'
       when c.data_type <> r.expected_type then 'TYPE_MISMATCH' else 'OK' end as result
from required r left join information_schema.columns c
  on c.table_schema = 'public' and c.table_name = r.table_name and c.column_name = r.column_name
order by r.table_name, r.column_name;
