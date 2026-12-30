-- Lets the web app show every technician's last known GPS fix (past 24 hours) without a shift code.
-- REVIEW BEFORE RUNNING. Read-only: it adds one function and changes no tables or policies.
-- Anyone with the public anon key (i.e. anyone who opens the web app) can call it.
-- Rollback: drop function public.fleet_open_latest();
create or replace function public.fleet_open_latest()
returns table(employee_id text, battery integer, charging boolean, lat double precision,
  lng double precision, accuracy double precision, fix_at timestamptz, seen_at timestamptz)
language sql security definer set search_path = '' stable
as $$
  select distinct on (t.employee_id) t.employee_id,t.battery,t.charging,t.lat,t.lng,t.accuracy,t.fix_at,t.seen_at
  from fleet_shift.latest t
  where t.lat is not null and t.lng is not null and t.fix_at > now() - interval '24 hours'
  order by t.employee_id, t.fix_at desc;
$$;
revoke all on function public.fleet_open_latest() from public;
grant execute on function public.fleet_open_latest() to anon, authenticated;
