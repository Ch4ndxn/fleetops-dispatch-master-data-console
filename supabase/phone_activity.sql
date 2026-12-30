create table fleet_shift.daily_activity(
 eid text primary key, day date not null, last_fix timestamptz not null,
 at_center boolean not null, center_s integer not null, travel_s integer not null, active_s integer not null
);
revoke all on fleet_shift.daily_activity from public,anon,authenticated;
create function fleet_shift.record_activity() returns trigger
language plpgsql security definer set search_path='' as $$
declare
 e text:=upper(trim(new.employee_id));
 d date:=(new.fix_at at time zone 'Asia/Kolkata')::date;
 t public.technicians%rowtype;
 prev fleet_shift.daily_activity%rowtype;
 near_names text[];
 gap integer:=0;
begin
 if new.ended or new.fix_at is null or new.fix_at < now()-interval '5 minutes'
 or new.fix_at > now()+interval '30 seconds' or d<>(now() at time zone 'Asia/Kolkata')::date
 or new.lat is null or new.lng is null or new.lat not between -90 and 90 or new.lng not between -180 and 180
 or new.accuracy>200 or new.accuracy<0 then return new; end if;
 select * into t from public.technicians where upper(trim(employee_id))=e and status='Active' limit 1;
 if not found then return new; end if;
 perform pg_advisory_xact_lock(hashtextextended('fleet_activity_'||e,0));
 select * into prev from fleet_shift.daily_activity where eid=e;
 if prev.last_fix>=new.fix_at then return new; end if;
 if prev.day=d and new.fix_at-prev.last_fix<=interval '5 minutes' then
  gap:=floor(extract(epoch from new.fix_at-prev.last_fix));
 end if;
 select array_agg(regexp_replace(lower(trim(name)),'_d$','')) into near_names
 from public.centers where active is not false and abs(latitude-new.lat)<0.002
 and sin(radians(latitude-new.lat)/2)^2+cos(radians(latitude))*cos(radians(new.lat))*sin(radians(longitude-new.lng)/2)^2
 <= sin(200.0/12742000)^2;
 insert into fleet_shift.daily_activity values(e,d,new.fix_at,near_names is not null,
  (case when prev.day=d then prev.center_s else 0 end)+case when prev.at_center then gap else 0 end,
  (case when prev.day=d then prev.travel_s else 0 end)+case when not prev.at_center then gap else 0 end,
  case when gap>0 then prev.active_s+gap else 0 end)
 on conflict(eid) do update set day=d,last_fix=excluded.last_fix,at_center=excluded.at_center,
 center_s=excluded.center_s,travel_s=excluded.travel_s,active_s=excluded.active_s;
 if near_names is null then return new; end if;
 insert into public.attendance(id,employee_id,technician_name,date,status,check_in_time,check_out_time,notes,verified_by,updated_at)
 select 'gps-'||d::text||'-'||e,e,t.name,d::text,'Present',to_char(new.fix_at at time zone 'Asia/Kolkata','HH24:MI'),'',
 'Automatic center arrival within 200 m','Auto (Android GPS)',now()
 where not exists(select 1 from public.attendance a where upper(trim(a.employee_id))=e and a.date=d::text)
 on conflict do nothing;
 insert into public.visit_logs(employee_id,tech_name,ticket_id,center_name,lat,lng,accuracy,action,visited_at)
 select distinct on(k.ticket_id) e,t.name,k.ticket_id,k.center_name,new.lat,new.lng,new.accuracy,'auto_arrived',new.fix_at
 from public.tickets k where k.assigned_technician_id=t.id and k.status not in ('Closed','Resolved')
 and regexp_replace(lower(trim(k.center_name)),'_d$','')=any(near_names)
 and not exists(select 1 from public.visit_logs v where upper(trim(v.employee_id))=e and v.ticket_id=k.ticket_id
 and (v.visited_at at time zone 'Asia/Kolkata')::date=d);
 return new;
end $$;
revoke all on function fleet_shift.record_activity() from public,anon,authenticated;
create trigger record_activity after insert or update of fix_at,lat,lng on fleet_shift.latest
for each row execute function fleet_shift.record_activity();
create function public.fleet_today_activity() returns table(employee_id text,center_s integer,travel_s integer,active_s integer)
language sql stable security definer set search_path='' as $$
 select a.eid,a.center_s,a.travel_s,a.active_s from fleet_shift.daily_activity a
 where exists (select 1 from auth.users u where u.id=auth.uid() and u.email_confirmed_at is not null
 and lower(u.email)='chandanchatterjee4455@gmail.com') and a.day=(now() at time zone 'Asia/Kolkata')::date and exists
 (select 1 from public.fleet_open_latest() f where upper(trim(f.employee_id))=a.eid);
$$;
revoke all on function public.fleet_today_activity() from public,anon;
grant execute on function public.fleet_today_activity() to authenticated;