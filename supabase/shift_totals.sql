create or replace function public.fleet_open_latest()
returns table(employee_id text,battery integer,charging boolean,lat double precision,lng double precision,accuracy double precision,fix_at timestamptz,seen_at timestamptz)
language sql stable security definer set search_path='' as $$
 select distinct on (t.employee_id) t.employee_id,t.battery,t.charging,t.lat,t.lng,t.accuracy,t.fix_at,t.seen_at
 from fleet_shift.latest t
 where exists(select 1 from auth.users u where u.id=auth.uid() and u.email_confirmed_at is not null and lower(u.email)='chandanchatterjee4455@gmail.com')
 and not t.ended and t.seen_at > now()-interval '24 hours'
 order by t.employee_id,t.seen_at desc;
$$;
revoke all on function public.fleet_open_latest() from public,anon;
grant execute on function public.fleet_open_latest() to authenticated;

create or replace function public.fleet_shift_totals() returns jsonb
language sql stable security definer set search_path='' as $$
 with live as (
 select distinct on (employee_id) employee_id,fix_at,battery,charging from fleet_shift.latest
 where not ended and seen_at between now()-interval '2 minutes' and now()
 order by employee_id,seen_at desc
 ), weekly as (
 select count(distinct employee_id) people,count(distinct session_hash) shifts
 from fleet_shift.history7 where seen_at>now()-interval '168 hours'
 )
 select jsonb_build_object(
 'online', count(*),
 'recent',(select count(distinct employee_id) from fleet_shift.latest where not ended and seen_at between now()-interval '24 hours' and now()),
 'gps',case when count(*)>=5 then count(*) filter(where fix_at>=now()-interval '5 minutes') end,
 'low',case when count(battery)>=5 then count(*) filter(where battery between 0 and 19) end,
 'charging',case when count(charging)>=5 then count(*) filter(where charging) end,
 'people',(select people from weekly),'shifts',(select shifts from weekly),
 'updated',now()) from live;
$$;
revoke all on function public.fleet_shift_totals() from public;
grant execute on function public.fleet_shift_totals() to anon,authenticated;