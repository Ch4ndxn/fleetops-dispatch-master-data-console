-- Admin-only session summaries. No new public location feed or raw history export.
create table fleet_shift.session_policy (
 singleton boolean primary key default true check(singleton),
 stale_hours integer not null default 0 check(stale_hours in (0,2,4,8,12)),
 days integer not null default 7 check(days between 1 and 7)
);
insert into fleet_shift.session_policy default values;
revoke all on fleet_shift.session_policy from public,anon,authenticated;

create function public.fleet_session_insights(p_code text,p_mode text default 'read',p_hours integer default null,p_days integer default null,p_digest text default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare n int; h int;
begin
 if p_code is null or length(p_code)<>32 or not exists(select from fleet_shift.admin_gate where digest=sha256(convert_to(p_code,'UTF8'))) then
   raise insufficient_privilege using message='Invalid admin code';
 end if;
 if p_mode='rotate' then
   if p_digest is null or p_digest !~ '^[0-9a-f]{64}$' then raise exception 'Invalid digest';end if;
   update fleet_shift.admin_gate set digest=decode(p_digest,'hex') where digest=sha256(convert_to(p_code,'UTF8'));
   if not found then raise exception 'Reload the panel';end if;
   insert into fleet_shift.control_events(employee,ref,action) values('Admin','','Code changed');
   return jsonb_build_object('changed',true);
 elsif p_mode='settings' then
   update fleet_shift.session_policy set stale_hours=p_hours,days=p_days;
   insert into fleet_shift.control_events(employee,ref,action) values('Admin','','Auto end hours '||p_hours||' / history days '||p_days);
 elsif p_mode is distinct from 'read' then raise exception 'Unknown action';end if;
 select days,stale_hours into n,h from fleet_shift.session_policy;
 return jsonb_build_object('days',n,'hours',h,
 'events',(select coalesce(jsonb_agg(to_jsonb(x)),'[]') from (select at,employee,left(ref,10) ref,action from fleet_shift.control_events order by at desc limit 100)x),
 'distance',(with points as (
   select employee_id,session_hash,fix_at,lat,lng,accuracy from fleet_shift.history7 where fix_at>=date_trunc('day',now(),'Asia/Kolkata')
   union select employee_id,session_hash,fix_at,lat,lng,accuracy from fleet_shift.history24 where fix_at>=date_trunc('day',now(),'Asia/Kolkata')
 ), steps as (
   select employee_id,extract(epoch from fix_at-lag(fix_at) over w) gap,
   12742000*asin(sqrt(least(1.0,sin(radians(lat-lag(lat) over w)/2)^2+cos(radians(lat))*cos(radians(lag(lat) over w))*sin(radians(lng-lag(lng) over w)/2)^2))) m,
   coalesce(accuracy,10)+coalesce(lag(accuracy) over w,10) noise
   from points where lat between -90 and 90 and lng between -180 and 180 and (lat<>0 or lng<>0) and coalesce(accuracy,0) between 0 and 50
   window w as (partition by employee_id,session_hash order by fix_at)
 ), totals as (select upper(trim(employee_id)) employee,round(sum(case when m>greatest(15,noise) and m/gap<=45 then m else 0 end)::numeric/1000,2) km,count(*) filter(where m>200 and m/gap>45) jumps
   from steps where gap>0 and gap<=120 group by 1)
 select coalesce(jsonb_agg(to_jsonb(t)),'[]') from totals t),
 'history',(with points as (
   select employee_id,session_hash,seen_at from fleet_shift.history7 where seen_at>=now()-n*interval '1 day'
   union all select employee_id,session_hash,seen_at from fleet_shift.history24 where seen_at>=now()-least(n,1)*interval '1 day'
   union all select employee_id,reader,seen_at from fleet_shift.latest where not ended and seen_at>=now()-n*interval '1 day'
 ), grouped as (
   select upper(trim(employee_id)) employee,left(encode(sha256(session_hash),'hex'),10) ref,min(seen_at) first_seen,max(seen_at) last_seen
   from points group by 1,session_hash order by max(seen_at) desc limit 500
 ) select coalesce(jsonb_agg(to_jsonb(g)),'[]') from grouped g));
end $$;
revoke all on function public.fleet_session_insights(text,text,integer,integer,text) from public;
grant execute on function public.fleet_session_insights(text,text,integer,integer,text) to anon,authenticated;

create function fleet_shift.end_stale() returns void language plpgsql security definer set search_path='' as $$
declare r record; hours int;
begin
 select stale_hours into hours from fleet_shift.session_policy for share;
 if hours=0 then return;end if;
 for r in select reader,upper(trim(employee_id)) employee from fleet_shift.latest where not ended and seen_at<now()-hours*interval '1 hour' order by 2,1 loop
   perform pg_advisory_xact_lock(hashtextextended('fleet_control_'||r.employee,0));
   update fleet_shift.latest l set ended=true,battery=null,charging=null,lat=null,lng=null,accuracy=null,fix_at=null,seen_at=now()
     where reader=r.reader and not ended and seen_at<now()-hours*interval '1 hour'
       and not exists(select from fleet_shift.chosen c where c.reader=l.reader);
   if found then
     insert into fleet_shift.blocked values(r.reader) on conflict do nothing;
     insert into fleet_shift.control_events(employee,ref,action) values(r.employee,encode(sha256(r.reader),'hex'),'Auto ended');
   end if;
 end loop;
end $$;
revoke all on function fleet_shift.end_stale() from public,anon,authenticated;
select cron.schedule('fleet_session_stale_check','*/15 * * * *','select fleet_shift.end_stale()');
