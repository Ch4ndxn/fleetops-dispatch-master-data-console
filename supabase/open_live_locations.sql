-- Lets the web app show every active technician's latest phone reading without a shift code.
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
  where not t.ended and t.seen_at > now() - interval '5 minutes'
  order by t.employee_id, t.seen_at desc;
$$;
revoke all on function public.fleet_open_latest() from public;
grant execute on function public.fleet_open_latest() to anon, authenticated;
