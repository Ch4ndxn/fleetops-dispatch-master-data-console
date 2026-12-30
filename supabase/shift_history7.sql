create table fleet_shift.history7 (
 employee_id text not null, session_hash bytea not null, seen_at timestamptz not null default now(),
 battery int, charging boolean, lat double precision, lng double precision, accuracy double precision, fix_at timestamptz,
 primary key(session_hash,seen_at)
);
alter table fleet_shift.history7 enable row level security;
revoke all on fleet_shift.history7 from public,anon,authenticated;
create index history7_time on fleet_shift.history7(seen_at);
create index history7_employee on fleet_shift.history7(employee_id,seen_at desc);
create unique index history7_fix on fleet_shift.history7(session_hash,fix_at) where fix_at is not null;
create function public.fleet_history7_write(p_view text,p_write text,p_employee text,p_battery integer default null,p_charging boolean default null,p_lat double precision default null,p_lng double precision default null,p_accuracy double precision default null,p_fix_ms bigint default null)
returns boolean language plpgsql security definer set search_path='' as $$
declare k bytea:=sha256(convert_to(p_view,'UTF8')); f timestamptz;
begin
 if not public.fleet_share_write(p_view,p_write,p_employee,p_battery,p_charging,p_lat,p_lng,p_accuracy,p_fix_ms,false) then return false; end if;
 select l.fix_at into f from fleet_shift.latest l where l.reader=k and l.writer=sha256(convert_to(p_write,'UTF8')) and l.employee_id=p_employee and not l.ended and l.fix_at=to_timestamp(p_fix_ms/1000.0) and p_lat=l.lat and p_lng=l.lng and l.fix_at between now()-interval '5 minutes' and now()+interval '30 seconds';
 if exists(select 1 from fleet_shift.history7 h where h.session_hash=k and h.fix_at=f) then f:=null;end if;
 insert into fleet_shift.history7(employee_id,session_hash,battery,charging,lat,lng,accuracy,fix_at)
 values(upper(trim(p_employee)),k,p_battery,p_charging,case when f is not null then p_lat end,case when f is not null then p_lng end,case when f is not null then p_accuracy end,f) on conflict do nothing;
 return true;
end $$;
revoke all on function public.fleet_history7_write from public;
grant execute on function public.fleet_history7_write to anon,authenticated;
create function public.fleet_history7_read(p_employee text default null,p_from timestamptz default null,p_to timestamptz default null)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare cutoff timestamptz:=now()-interval '168 hours';
begin
 if not exists(select 1 from auth.users u where u.id=auth.uid() and u.email_confirmed_at is not null and lower(u.email)='chandanchatterjee4455@gmail.com') then raise insufficient_privilege; end if;
 if p_employee is null then
 return (with latest as (select distinct on(employee_id) employee_id,seen_at,battery,charging,seen_at battery_at from fleet_shift.history7 where seen_at>cutoff order by employee_id,seen_at desc),
 gps as (select distinct on(employee_id) employee_id,lat,lng,accuracy,fix_at from fleet_shift.history7 where seen_at>cutoff and fix_at>cutoff order by employee_id,fix_at desc)
 select coalesce(jsonb_agg(to_jsonb(x)),'[]'::jsonb) from (select * from latest left join gps using(employee_id)) x);
 end if;
 return (select coalesce(jsonb_agg(to_jsonb(x) order by x.recorded_at),'[]'::jsonb) from (
 select distinct on(session_hash,date_trunc('minute',coalesce(fix_at,seen_at))) lat,lng,accuracy,battery,charging,coalesce(fix_at,seen_at) recorded_at,dense_rank() over(order by session_hash) segment
 from fleet_shift.history7 where employee_id=upper(trim(p_employee)) and seen_at>cutoff and coalesce(fix_at,seen_at)>cutoff and coalesce(fix_at,seen_at) between coalesce(p_from,cutoff) and coalesce(p_to,now())
 order by session_hash,date_trunc('minute',coalesce(fix_at,seen_at)),fix_at desc nulls last,seen_at desc) x);
end $$;
revoke all on function public.fleet_history7_read from public,anon;
grant execute on function public.fleet_history7_read to authenticated;
select cron.schedule('fleet_history7_expiry','* * * * *',$job$delete from fleet_shift.history7 where seen_at<=now()-interval '168 hours' or fix_at<=now()-interval '168 hours'$job$);