-- Private latest reading. Only the two invoker RPCs are exposed through the Data API.
create schema fleet_shift;
revoke all on schema fleet_shift from public, anon, authenticated;
grant usage on schema fleet_shift to anon, authenticated;
create table fleet_shift.latest (
  reader bytea primary key, writer bytea not null, employee_id text not null,
  battery integer check (battery between 0 and 100), charging boolean,
  lat double precision check (lat between -90 and 90), lng double precision check (lng between -180 and 180),
  accuracy double precision check (accuracy between 0 and 100000),
  fix_at timestamptz, seen_at timestamptz not null default now(), ended boolean not null default false
);
revoke all on fleet_shift.latest from public, anon, authenticated;
grant select,insert,update on fleet_shift.latest to anon, authenticated;
alter table fleet_shift.latest enable row level security;
create policy read_one on fleet_shift.latest for select to anon,authenticated
  using (reader=decode(current_setting('fleet.reader',true),'hex'));
create policy create_one on fleet_shift.latest for insert to anon,authenticated
  with check (reader=decode(current_setting('fleet.reader',true),'hex') and writer=decode(current_setting('fleet.writer',true),'hex'));
create policy write_one on fleet_shift.latest for update to anon,authenticated
  using (reader=decode(current_setting('fleet.reader',true),'hex') and writer=decode(current_setting('fleet.writer',true),'hex'))
  with check (reader=decode(current_setting('fleet.reader',true),'hex') and writer=decode(current_setting('fleet.writer',true),'hex'));

create function public.fleet_share_write(p_view text,p_write text,p_employee text,p_battery int default null,
  p_charging boolean default null,p_lat float8 default null,p_lng float8 default null,p_accuracy float8 default null,
  p_fix_ms bigint default null,p_end boolean default false)
returns boolean language plpgsql security invoker set search_path='' as $$
declare
  r bytea:=sha256(convert_to(p_view,'UTF8'));
  w bytea:=sha256(convert_to(p_write,'UTF8'));
  ts timestamptz:=to_timestamp(p_fix_ms/1000.0);
  ending boolean:=coalesce(p_end,false);
begin
  if coalesce(p_view,'') !~ '^[a-f0-9]{32}$' or coalesce(p_write,'') !~ '^[a-f0-9]{32}$' or p_view=p_write
    or coalesce(length(trim(p_employee)),0) not between 1 and 80 then return false; end if;
  perform set_config('fleet.reader',encode(r,'hex'),true);
  perform set_config('fleet.writer',encode(w,'hex'),true);
  if not ending and not exists(select 1 from public.technicians where employee_id=p_employee and status='Active') then return false; end if;
  if ending or ts is null or ts not between now()-interval '5 minutes' and now()+interval '30 seconds'
     or p_lat is null or p_lng is null then
    ts:=null; p_lat:=null; p_lng:=null; p_accuracy:=null;
  end if;
  if ending then p_battery:=null; p_charging:=null; end if;
  insert into fleet_shift.latest as t(reader,writer,employee_id,battery,charging,lat,lng,accuracy,fix_at,ended)
    values (r,w,p_employee,p_battery,p_charging,p_lat,p_lng,p_accuracy,ts,ending)
    on conflict(reader) do update set
      battery=excluded.battery, charging=excluded.charging, seen_at=now(), ended=ending,
      lat=case when ending or ts>t.fix_at or t.fix_at is null then p_lat else t.lat end,
      lng=case when ending or ts>t.fix_at or t.fix_at is null then p_lng else t.lng end,
      accuracy=case when ending or ts>t.fix_at or t.fix_at is null then p_accuracy else t.accuracy end,
      fix_at=case when ending or ts>t.fix_at or t.fix_at is null then ts else t.fix_at end
    where not t.ended and t.writer=w and t.employee_id=p_employee;
  return found;
end $$;

create function public.fleet_share_read(p_view text)
returns table(employee_id text,battery integer,charging boolean,lat float8,lng float8,accuracy float8,fix_at timestamptz,seen_at timestamptz)
language plpgsql security invoker set search_path='' as $$
declare r bytea:=sha256(convert_to(p_view,'UTF8'));
begin
  if coalesce(p_view,'') !~ '^[a-f0-9]{32}$' then return; end if;
  perform set_config('fleet.reader',encode(r,'hex'),true);
  return query select t.employee_id,t.battery,t.charging,t.lat,t.lng,t.accuracy,t.fix_at,t.seen_at
    from fleet_shift.latest t where t.reader=r and not t.ended and t.seen_at>now()-interval '5 minutes';
end $$;
revoke all on function public.fleet_share_write(text,text,text,int,boolean,float8,float8,float8,bigint,boolean),public.fleet_share_read(text) from public;
grant execute on function public.fleet_share_write(text,text,text,int,boolean,float8,float8,float8,bigint,boolean),public.fleet_share_read(text) to anon, authenticated;
notify pgrst, 'reload schema';
-- Routine housekeeping on new shifts. No direct call grants and no user-specified arguments.
create function fleet_shift.expire_old() returns trigger language plpgsql security definer set search_path='' as $$
begin
  delete from fleet_shift.latest where seen_at < now()-interval '24 hours';
  return null;
end $$;
revoke all on function fleet_shift.expire_old() from public,anon,authenticated;
create trigger expire_on_new_shift after insert on fleet_shift.latest for each row execute function fleet_shift.expire_old();
