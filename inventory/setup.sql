-- Run once in the FleetOps Supabase SQL editor. Save both generated tokens privately.
begin;
create schema fleet_feed;
revoke all on schema fleet_feed from public, anon, authenticated;
create table fleet_feed.keys (kind text primary key, digest bytea not null);
create table fleet_feed.daily (day date primary key, synced_at timestamptz not null, payload jsonb not null);
alter table fleet_feed.keys enable row level security;
alter table fleet_feed.daily enable row level security;
create function public.fleet_inventory_push(token text,snapshot jsonb) returns void
language plpgsql security definer set search_path='' as $$
begin
 if not exists(select from fleet_feed.keys where kind='write' and digest=sha256(convert_to(token,'UTF8'))) then
 raise exception 'Invalid sync token' using errcode='42501'; end if;
 if jsonb_typeof(snapshot->'rows') is distinct from 'array' or coalesce(jsonb_array_length(snapshot->'rows'),0)<1
 or jsonb_typeof(snapshot->'days') is distinct from 'number' then raise exception 'Invalid snapshot'; end if;
 insert into fleet_feed.daily values ((now() at time zone 'Asia/Kolkata')::date,now(),snapshot)
 on conflict(day) do update set synced_at=excluded.synced_at,payload=excluded.payload;
 delete from fleet_feed.daily where day < (now() at time zone 'Asia/Kolkata')::date-89;
end $$;
create function public.fleet_inventory_read(token text, archive date default null) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not exists(select from fleet_feed.keys where kind='read' and digest=sha256(convert_to(token,'UTF8'))) then
 raise exception 'Invalid inventory key' using errcode='42501'; end if;
 return (select jsonb_build_object('time',synced_at,'data',payload) from fleet_feed.daily
 where archive is null or day=archive order by day desc limit 1);
end $$;
revoke all on function public.fleet_inventory_push(text,jsonb),public.fleet_inventory_read(text,date) from public,anon,authenticated;
grant execute on function public.fleet_inventory_push(text,jsonb) to anon;
grant execute on function public.fleet_inventory_read(text,date) to anon,authenticated;
commit;
with secrets as materialized (
 select kind,gen_random_uuid()::text || gen_random_uuid()::text as token from (values ('read'),('write')) t(kind)
), saved as (insert into fleet_feed.keys select kind,sha256(convert_to(token,'UTF8')) from secrets returning kind)
select kind,token from secrets join saved using(kind);
