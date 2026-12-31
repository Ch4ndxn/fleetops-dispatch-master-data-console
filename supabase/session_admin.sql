-- Provision only the SHA-256 digest of a random 128-bit code separately.
create table fleet_shift.admin_gate(singleton boolean primary key default true check(singleton),digest bytea not null);
create table fleet_shift.chosen(employee text primary key,reader bytea not null unique references fleet_shift.latest(reader) on delete cascade);
create table fleet_shift.blocked(reader bytea primary key);
create table fleet_shift.control_events(at timestamptz not null default clock_timestamp(),employee text not null,ref text not null,action text not null);
revoke all on fleet_shift.admin_gate,fleet_shift.chosen,fleet_shift.blocked,fleet_shift.control_events from public,anon,authenticated;

create function fleet_shift.guard_session() returns trigger language plpgsql security definer set search_path='' as $$
begin
 if exists(select from fleet_shift.blocked where reader=new.reader) then return null; end if;
 if tg_op='UPDATE' and new.ended then
   delete from fleet_shift.chosen where reader=new.reader;
 end if;
 return new;
end $$;
revoke all on function fleet_shift.guard_session() from public,anon,authenticated;
create trigger guard_session before insert or update on fleet_shift.latest for each row execute function fleet_shift.guard_session();

create function fleet_shift.selected(e text,r bytea) returns boolean language sql stable set search_path='' as $$
 select not exists(select from fleet_shift.chosen where employee=upper(trim(e)) and reader<>r)
$$;
revoke all on function fleet_shift.selected(text,bytea) from public,anon,authenticated;

create function public.fleet_session_admin(p_code text,p_action text default 'list',p_ref text default null,p_employee text default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare target fleet_shift.latest%rowtype; result jsonb; who text:=upper(trim(p_employee));
begin
 if p_code is null or length(p_code)<>32 or not exists(select 1 from fleet_shift.admin_gate where digest=sha256(convert_to(p_code,'UTF8'))) then
   raise insufficient_privilege using message='Invalid admin code';
 end if;
 if p_action is null or p_action not in ('list','primary','terminate','auto') then raise exception 'Unknown action'; end if;
 if p_action<>'list' then
   perform pg_advisory_xact_lock(hashtextextended('fleet_control_'||who,0));
   select * into target from fleet_shift.latest l where not l.ended and upper(trim(l.employee_id))=who
    and encode(sha256(l.reader),'hex')=p_ref for update;
   if not found then raise exception 'Session has ended. Refresh the list.'; end if;
   if p_action='primary' then
     if target.seen_at<now()-interval '5 minutes' then raise exception 'Choose a phone that reported in the last five minutes.';end if;
     insert into fleet_shift.chosen values(who,target.reader) on conflict(employee) do update set reader=excluded.reader;
   elsif p_action='auto' then
     delete from fleet_shift.chosen where employee=who and reader=target.reader;
     if not found then raise exception 'Primary session changed. Refresh the list.';end if;
   else
     update fleet_shift.latest set ended=true,battery=null,charging=null,lat=null,lng=null,accuracy=null,fix_at=null,seen_at=now()
       where reader=target.reader and not ended;
     if not found then raise exception 'Could not end session';end if;
     insert into fleet_shift.blocked values(target.reader) on conflict do nothing;
   end if;
   insert into fleet_shift.control_events(employee,ref,action) values(who,p_ref,p_action);
 end if;
 select coalesce(jsonb_agg(to_jsonb(s) order by s.employee,s.seen desc),'[]'::jsonb) into result from (
  select upper(trim(l.employee_id)) employee,
    (select t.name from public.technicians t where t.employee_id=l.employee_id limit 1) name,
    encode(sha256(l.reader),'hex') ref,l.battery,l.charging,l.seen_at seen,l.fix_at fix,
    (c.reader is not null) pinned,l.seen_at>=now()-interval '5 minutes' fresh,
    count(*) over(partition by upper(trim(l.employee_id))) sessions
  from fleet_shift.latest l left join fleet_shift.chosen c on c.reader=l.reader
  where not l.ended
 ) s;
 return result;
end $$;
revoke all on function public.fleet_session_admin from public;
grant execute on function public.fleet_session_admin to anon,authenticated;

CREATE OR REPLACE FUNCTION public.fleet_open_latest()
 RETURNS TABLE(employee_id text, battery integer, charging boolean, lat double precision, lng double precision, accuracy double precision, fix_at timestamp with time zone, seen_at timestamp with time zone)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select distinct on (t.employee_id) t.employee_id,t.battery,t.charging,t.lat,t.lng,t.accuracy,t.fix_at,t.seen_at
  from fleet_shift.latest t
  where not t.ended and fleet_shift.selected(t.employee_id,t.reader) and t.lat is not null and t.lng is not null and t.fix_at > now() - interval '24 hours'
  order by t.employee_id, t.fix_at desc;
$function$
;
CREATE OR REPLACE FUNCTION fleet_shift.record_activity()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
 e text:=upper(trim(new.employee_id));
 d date:=(new.fix_at at time zone 'Asia/Kolkata')::date;
 t public.technicians%rowtype;
 prev fleet_shift.daily_activity%rowtype;
 near_names text[];
 gap integer:=0;
begin
 if not fleet_shift.selected(new.employee_id,new.reader) then return new; end if;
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
end $function$
;
CREATE OR REPLACE FUNCTION fleet_shift.save24(p_view text, p_write text, p_employee text, p_battery integer, p_charging boolean, p_lat double precision, p_lng double precision, p_accuracy double precision, p_fix_ms bigint)
 RETURNS boolean
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare k bytea:=sha256(convert_to(p_view,'UTF8')); f timestamptz;
begin
 if not public.fleet_share_write(p_view,p_write,p_employee,p_battery,p_charging,p_lat,p_lng,p_accuracy,p_fix_ms,false) then return false;end if;
 if not fleet_shift.selected(p_employee,k) then return true;end if;
 select l.fix_at into f from fleet_shift.latest l where l.reader=k and l.writer=sha256(convert_to(p_write,'UTF8')) and l.employee_id=p_employee and not l.ended and l.fix_at=to_timestamp(p_fix_ms/1000.0) and p_lat=l.lat and p_lng=l.lng and l.fix_at between now()-interval '5 minutes' and now()+interval '30 seconds';
 if exists(select 1 from fleet_shift.history24 h where h.session_hash=k and h.fix_at=f) then f:=null;end if;
 insert into fleet_shift.history24(employee_id,session_hash,battery,charging,lat,lng,accuracy,fix_at)
 values(upper(trim(p_employee)),k,p_battery,p_charging,case when f is not null then p_lat end,case when f is not null then p_lng end,case when f is not null then p_accuracy end,f);
 return true;
end $function$
;
CREATE OR REPLACE FUNCTION public.fleet_history7_write(p_view text, p_write text, p_employee text, p_battery integer DEFAULT NULL::integer, p_charging boolean DEFAULT NULL::boolean, p_lat double precision DEFAULT NULL::double precision, p_lng double precision DEFAULT NULL::double precision, p_accuracy double precision DEFAULT NULL::double precision, p_fix_ms bigint DEFAULT NULL::bigint)
 RETURNS boolean
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare k bytea:=sha256(convert_to(p_view,'UTF8')); f timestamptz;
begin
 if not public.fleet_share_write(p_view,p_write,p_employee,p_battery,p_charging,p_lat,p_lng,p_accuracy,p_fix_ms,false) then return false; end if;
 if not fleet_shift.selected(p_employee,k) then return true;end if;
 select l.fix_at into f from fleet_shift.latest l where l.reader=k and l.writer=sha256(convert_to(p_write,'UTF8')) and l.employee_id=p_employee and not l.ended and l.fix_at=to_timestamp(p_fix_ms/1000.0) and p_lat=l.lat and p_lng=l.lng and l.fix_at between now()-interval '5 minutes' and now()+interval '30 seconds';
 if exists(select 1 from fleet_shift.history7 h where h.session_hash=k and h.fix_at=f) then f:=null;end if;
 insert into fleet_shift.history7(employee_id,session_hash,battery,charging,lat,lng,accuracy,fix_at)
 values(upper(trim(p_employee)),k,p_battery,p_charging,case when f is not null then p_lat end,case when f is not null then p_lng end,case when f is not null then p_accuracy end,f) on conflict do nothing;
 return true;
end $function$
;