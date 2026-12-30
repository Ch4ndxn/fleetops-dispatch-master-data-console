create schema fleet_source;
revoke all on schema fleet_source from public,anon,authenticated;
create extension if not exists http with schema extensions;
create function fleet_source.fetch_tab(tab text) returns jsonb language plpgsql set search_path='' as $$
declare r extensions.http_response; doc jsonb; spec text;
begin
  spec:=case tab when 'City_Inventory' then 'City_Inventory&range=A5:Q3000'
    when 'Calc_Transit' then 'Calc_Transit&range=A5:Q3000'
    when 'Consumption_Log' then 'Consumption_Log&range=B5:H3022' end;
  if spec is null then raise exception 'Unexpected tab';end if;
  perform set_config('http.curlopt_timeout_ms','11000',true);
  select * into r from extensions.http_get('https://docs.google.com/spreadsheets/d/REPLACE_WITH_SOURCE_ID/gviz/tq?headers=1&tqx=out:json&sheet='||spec);
  if r.status<>200 or length(r.content)>3000000 then raise exception 'Could not fetch % HTTP %',tab,r.status;end if;
  doc:=substring(r.content from position('{' in r.content) for length(r.content)-position('{' in r.content)-1)::jsonb;
  if doc->>'status' is distinct from 'ok' or coalesce(jsonb_array_length(doc->'table'->'rows'),0)=0 then raise exception 'Empty or invalid %',tab;end if;
  return doc->'table';
end $$;
create function fleet_source.matrix(doc jsonb) returns table(city text,sku text,part text,units numeric)
language sql immutable set search_path='' as $$
 select trim(doc->'cols'->i->>'label'), trim(z->'c'->0->>'v'),trim(z->'c'->1->>'v'),(z->'c'->i->>'v')::numeric
 from jsonb_array_elements(doc->'rows') z cross join generate_series(3,jsonb_array_length(doc->'cols')-1) i
 where coalesce(trim(z->'c'->0->>'v'),'') not in ('','0','-','–','—')
$$;
-- The HTTP extension is new to this project. No client can invoke its network helpers.
do $$declare f regprocedure;begin
 for f in select p.oid::regprocedure from pg_proc p join pg_depend d on d.objid=p.oid and d.classid='pg_proc'::regclass
  join pg_extension x on x.oid=d.refobjid and d.refclassid='pg_extension'::regclass where x.extname='http' and d.deptype='e'
 loop execute format('revoke execute on function %s from public, anon, authenticated',f);end loop;
end$$;

create table fleet_source.baseline(city text,sku text,hand numeric not null,transit numeric not null,matched numeric not null default 0,primary key(city,sku));
insert into fleet_source.baseline(city,sku,hand,transit)
 select s.city,s.sku,s.qty+coalesce(u.used,0)-coalesce(a.delta,0),0
 from fleet_bag.stock s left join (select city,sku,sum(qty) used from fleet_bag.usage_log group by 1,2) u using(city,sku)
 left join (select city,sku,sum(balance-before_qty) delta from fleet_bag.adjustments group by 1,2) a using(city,sku);
create table fleet_source.status(id boolean primary key default true check(id),last_attempt timestamptz,last_success timestamptz,
  applied integer, error text,ignored integer,initial_log jsonb);
insert into fleet_source.status default values;
create function fleet_source.consumed(doc jsonb) returns table(city text,sku text,ticket text,qty numeric)
language sql immutable set search_path='' as $$
 select trim(r->'c'->0->>'v'),trim(r->'c'->2->>'v'),upper(trim(r->'c'->6->>'v')),sum((r->'c'->4->>'v')::numeric)
 from jsonb_array_elements(doc->'rows') r
 where coalesce(trim(r->'c'->6->>'v'),'')<>'' and (r->'c'->4->>'v')::numeric>0 group by 1,2,3
$$;

create function fleet_source.apply_snapshot(hand_doc jsonb,transit_doc jsonb,log_doc jsonb) returns integer
language plpgsql set search_path='' as $$
declare initial jsonb; invalid int; adds int; affected int; total int;
begin
 if hand_doc->'cols'->0->>'label' is distinct from 'Part Code' or transit_doc->'cols'->0->>'label' is distinct from 'Part Code'
  or log_doc->'cols'->2->>'label' is distinct from 'Part Code' or log_doc->'cols'->4->>'label' is distinct from 'Qty Used'
  or log_doc->'cols'->6->>'label' is distinct from 'Job Card / Ticket No.'
  or jsonb_array_length(hand_doc->'cols')<>17 or jsonb_array_length(transit_doc->'cols')<>17
  then raise exception 'Check source headers';end if;
 select initial_log into initial from fleet_source.status for update;
 if initial is null then
  select jsonb_agg(to_jsonb(t)) into initial from fleet_source.consumed(log_doc) t;
  if jsonb_array_length(initial)<1 or initial is null then raise exception 'Empty usage baseline';end if;
  update fleet_source.status set initial_log=initial;
 end if;
 -- Staging rows exist only for the current database transaction.
 create temporary table source_snapshot(city text,sku text,part text,hand numeric,transit numeric,matched numeric default 0,primary key(city,sku)) on commit drop;
 insert into pg_temp.source_snapshot(city,sku,part,hand,transit)
 select h.city,h.sku,h.part,h.units,t.units
 from fleet_source.matrix(hand_doc) h left join fleet_source.matrix(transit_doc) t
 on t.sku=h.sku and t.city=h.city and lower(t.part)=lower(h.part);
 select count(*) into total from pg_temp.source_snapshot;
 if total=0 or exists(select from fleet_source.baseline b left join pg_temp.source_snapshot x using(city,sku) where x.sku is null)
 or exists(select from pg_temp.source_snapshot where hand is null or transit is null or part is null or part='' or transit<0
   or abs(hand)>1000000 or transit>1000000 or scale(trim_scale(hand))>3 or scale(trim_scale(transit))>3
   or length(sku)>96 or length(part)>240)
 or exists(select from pg_temp.source_snapshot x join fleet_bag.stock s using(city,sku)
  where not s.fractional and (mod(x.hand,1)<>0 or mod(x.transit,1)<>0))
 or exists(select from pg_temp.source_snapshot x where not exists(select from fleet_source.baseline b where b.city=x.city))
 then raise exception 'Incomplete or invalid stock matrix';end if;
 select jsonb_array_length(hand_doc->'rows')-total/14 into invalid;
 -- New complete part rows must have a real code and agree in both matrices.
 insert into fleet_bag.stock(city,sku,name,qty,fractional)
 select x.city,x.sku,x.part,0,(mod(x.hand,1)<>0 or mod(x.transit,1)<>0) from pg_temp.source_snapshot x
 where x.sku ~ '^[A-Za-z0-9][A-Za-z0-9._/-]+$' and not exists(select from fleet_bag.stock b where b.city=x.city and b.sku=x.sku);
 get diagnostics adds=row_count;
 if adds>280 or exists(select from pg_temp.source_snapshot x left join fleet_bag.stock b using(city,sku) where b.sku is null)
 then raise exception 'Review unexpected part codes';end if;
 insert into fleet_source.baseline(city,sku,hand,transit) select city,sku,0,0 from pg_temp.source_snapshot on conflict do nothing;
 -- Freeze stock only after remote reads and validation. Concurrent edits before this point are preserved.
 perform 1 from fleet_bag.stock order by city,sku for update;
 with device as (select city,sku,upper(trim(ticket)) ticket,sum(qty) qty from fleet_bag.usage_log group by 1,2,3),
 original as (select * from jsonb_to_recordset(initial) as v(city text,sku text,ticket text,qty numeric)),
 overlap_qty as (
   select g.city,g.sku,sum(least(d.qty,greatest(0,g.qty-coalesce(o.qty,0)))) matched
   from fleet_source.consumed(log_doc) g join device d using(city,sku,ticket) left join original o using(city,sku,ticket)
   group by g.city,g.sku)
 update pg_temp.source_snapshot x set matched=o.matched from overlap_qty o where x.city=o.city and x.sku=o.sku;
 with changes as materialized (
  select s.city,s.sku,s.qty old_qty,s.incoming old_incoming,s.target,
    s.qty+x.hand-b.hand+x.matched-b.matched as new_qty,
    case when x.transit<>b.transit then x.transit else s.incoming end new_incoming,
    x.matched-b.matched credit
  from fleet_bag.stock s join pg_temp.source_snapshot x using(city,sku) join fleet_source.baseline b using(city,sku)
  where (x.hand,x.transit,x.matched) is distinct from (b.hand,b.transit,b.matched)
 ), changed as (
  update fleet_bag.stock s set qty=c.new_qty,incoming=c.new_incoming,version=s.version+1
  from changes c where s.city=c.city and s.sku=c.sku
  returning s.city,s.sku,c.old_qty,s.qty,c.old_incoming,s.incoming,s.target,c.credit)
 insert into fleet_bag.adjustments(request,operator,city,sku,action,before_qty,balance,before_incoming,incoming,before_target,target,ref)
 select gen_random_uuid(),'Vendor feed',city,sku,'Sheet update',old_qty,qty,old_incoming,incoming,target,target,
   case when credit=0 then 'City inventory' else 'Matched ticket adjustment '||credit end from changed;
 get diagnostics affected=row_count;
 update fleet_source.baseline b set hand=x.hand,transit=x.transit,matched=x.matched
 from pg_temp.source_snapshot x where b.city=x.city and b.sku=x.sku and
 (x.hand,x.transit,x.matched) is distinct from (b.hand,b.transit,b.matched);
 update fleet_source.status set last_attempt=clock_timestamp(),last_success=clock_timestamp(),applied=affected,error=null,ignored=invalid;
 drop table pg_temp.source_snapshot;
 return affected;
end $$;

create function fleet_source.pull() returns integer language plpgsql set search_path='' as $$
declare h jsonb; t jsonb; l jsonb;
begin
 if not pg_try_advisory_xact_lock(20261230,140148) then return -2;end if;
 h:=fleet_source.fetch_tab('City_Inventory');
 t:=fleet_source.fetch_tab('Calc_Transit');
 l:=fleet_source.fetch_tab('Consumption_Log');
 return fleet_source.apply_snapshot(h,t,l);
exception when others then
 update fleet_source.status set last_attempt=clock_timestamp(),error=left(sqlstate||' '||sqlerrm,200),applied=0;
 return -1;
end $$;
revoke all on all functions in schema fleet_source from public,anon,authenticated;
revoke all on all tables in schema fleet_source from public,anon,authenticated;
alter table fleet_source.status enable row level security;
alter table fleet_source.baseline enable row level security;
create extension if not exists pg_cron;
select cron.schedule('fleetops-vendor-stock-minute','* * * * *','select fleet_source.pull()');
