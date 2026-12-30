-- Requires shift_sharing.sql. No existing code-only shift is made discoverable.
begin;
alter table fleet_shift.latest
  add column monitor_start timestamptz,
  add column health jsonb,
  add column trail jsonb not null default '[]';
create table fleet_shift.dispatchers(user_id uuid primary key references auth.users(id) on delete cascade);
revoke all on fleet_shift.dispatchers from public,anon,authenticated;
alter table fleet_shift.dispatchers enable row level security;

create function fleet_shift.clear_monitor() returns trigger language plpgsql set search_path='' as $$
begin
  if new.ended then
    new.health=null; new.monitor_start=null; new.trail='[]';
  end if;
  return new;
end $$;
create trigger clear_monitor before update on fleet_shift.latest for each row execute function fleet_shift.clear_monitor();

create function public.fleet_monitor_write(p_view text,p_write text,p_employee text,p_start bigint,p_health jsonb,
 p_battery int default null,p_charging boolean default null,p_lat float8 default null,p_lng float8 default null,
 p_accuracy float8 default null,p_fix_ms bigint default null)
returns boolean language plpgsql security invoker set search_path='' as $$
declare
  started timestamptz:=to_timestamp(p_start/1000.0);
  r bytea:=sha256(convert_to(p_view,'UTF8'));
  t fleet_shift.latest%rowtype;
begin
  if started is null or started not between now()-interval '24 hours' and now()+interval '30 seconds'
    or jsonb_typeof(p_health) is distinct from 'object' or length(p_health::text)>1024 then return false; end if;
  if not public.fleet_share_write(p_view,p_write,p_employee,p_battery,p_charging,p_lat,p_lng,p_accuracy,
     case when p_fix_ms>=p_start then p_fix_ms end,false) then return false; end if;
  select * into strict t from fleet_shift.latest where reader=r;
  if t.monitor_start is not null and t.monitor_start<>started then raise exception 'Shift mismatch'; end if;
  -- Only sample fresh fixes. Keep at most 720 one-minute samples in the private row.
  if t.fix_at>=started and t.fix_at>=coalesce((t.trail->-1->>'recorded_at')::timestamptz+interval '60 seconds',started)
    and t.accuracy between 0 and 50 then
    if jsonb_array_length(t.trail)>=720 then t.trail=t.trail-0; end if;
    t.trail=t.trail||jsonb_build_array(jsonb_build_object('lat',t.lat,'lng',t.lng,'accuracy',t.accuracy,'recorded_at',t.fix_at));
  end if;
  update fleet_shift.latest set monitor_start=started,health=p_health,trail=t.trail where reader=r;
  return found;
end $$;
revoke all on function public.fleet_monitor_write(text,text,text,bigint,jsonb,int,boolean,float8,float8,float8,bigint) from public;
grant execute on function public.fleet_monitor_write(text,text,text,bigint,jsonb,int,boolean,float8,float8,float8,bigint) to anon,authenticated;

-- Keep definer privileges in the private schema. Never return either capability hash.
create function fleet_shift.monitor(p_employee text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
  if not exists(select 1 from fleet_shift.dispatchers where user_id=auth.uid()) then
    raise insufficient_privilege using message='Dispatcher access required';
  end if;
  return coalesce((select jsonb_agg(jsonb_build_object(
    'employee_id',s.employee_id,'battery',s.battery,'charging',s.charging,
    'seen_at',s.seen_at,'fix_at',s.fix_at,'lat',s.lat,'lng',s.lng,'accuracy',s.accuracy,
    'started',s.monitor_start,'health',s.health,
    'trail',case when p_employee is not null then s.trail end))
    from (select distinct on (employee_id) * from fleet_shift.latest
      where not ended and monitor_start is not null and seen_at>now()-interval '5 minutes'
      and (p_employee is null or employee_id=p_employee)
      order by employee_id,seen_at desc) s),'[]'::jsonb);
end $$;
create function public.fleet_monitor_read(p_employee text default null) returns jsonb
language sql stable security invoker set search_path='' as $$ select fleet_shift.monitor(p_employee) $$;
revoke all on function fleet_shift.monitor(text),public.fleet_monitor_read(text) from public,anon;
grant execute on function fleet_shift.monitor(text),public.fleet_monitor_read(text) to authenticated;
notify pgrst,'reload schema';
commit;
