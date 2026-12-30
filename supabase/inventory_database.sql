-- Apply after shared_bag.sql. Retain every existing city balance, pairing and ticket movement.
drop function if exists public.fleet_bag_sync(jsonb);
drop function if exists fleet_bag.bridge(jsonb);
delete from fleet_bag.sync_key;
do $$begin
  if to_regprocedure('public.fleet_inventory_push(text,jsonb)') is not null then
    revoke execute on function public.fleet_inventory_push(text,jsonb) from public,anon,authenticated;
  end if;
end$$;

alter table fleet_bag.stock add column target numeric(14,3) check(target>=0),
  add column incoming numeric(14,3) not null default 0 check(incoming>=0);
create table fleet_bag.managers(digest bytea primary key,operator text not null);
create table fleet_bag.adjustments(
 request uuid primary key, operator text not null,city text not null,sku text not null,action text not null,
 before_qty numeric not null, balance numeric not null, before_incoming numeric not null,incoming numeric not null,
 before_target numeric,target numeric,ref text not null,recorded_at timestamptz not null default now(),
 foreign key(city,sku) references fleet_bag.stock);
revoke all on fleet_bag.managers,fleet_bag.adjustments from public,anon,authenticated;
alter table fleet_bag.managers enable row level security;
alter table fleet_bag.adjustments enable row level security;

create function fleet_bag.console(p jsonb) returns jsonb language plpgsql security definer set search_path='' as $$
declare who text; mode text:=p->>'action'; s fleet_bag.stock%rowtype; old fleet_bag.adjustments%rowtype;
  n numeric; b numeric; transit numeric; goal numeric; rid uuid; reason text:=trim(p->>'ref');
begin
  select operator into who from fleet_bag.managers where digest=sha256(convert_to(p->>'key','UTF8'));
  if who is null then raise insufficient_privilege using message='Inventory access key required'; end if;
  if mode='read' then
    return jsonb_build_object('at',now(),'rows',(select jsonb_agg(jsonb_build_object(
      'city',t.city,'code',t.sku,'name',t.name,'hand',t.qty,'target',t.target,'incoming',t.incoming,
      'used',coalesce(u.used,0),'version',t.version,'fractional',t.fractional,
      'issue',case when t.qty<0 then 'Check negative balance' else '' end) order by t.city,t.name)
      from fleet_bag.stock t left join
       (select city,sku,sum(qty) used from fleet_bag.usage_log where used_at>=now()-interval '30 days' group by city,sku) u using(city,sku)));
  elsif mode='history' then
    return coalesce((select jsonb_agg(to_jsonb(h) order by h.at desc) from (
     select * from (
      select used_at as at,city,sku,employee as actor,'Consumed' as event,-qty as delta,balance,
         concat_ws(' · ',ticket,vehicle,centre,'Warranty '||warranty,nullif(note,'')) as details from fleet_bag.usage_log
      union all
      select recorded_at,city,sku,operator,action,balance-before_qty,balance,
        concat_ws(' · ',ref,case when incoming<>before_incoming then 'In transit '||incoming end,
           case when target is distinct from before_target then 'Target '||target end) from fleet_bag.adjustments
     ) changes where (nullif(p->>'city','') is null or city=p->>'city') and (nullif(p->>'sku','') is null or sku=p->>'sku')
     order by at desc limit 500) h),'[]'::jsonb);
  end if;
  if coalesce(mode,'') not in ('Receive','Receive shipment','Set in transit','Stock count','Set target')
    or coalesce(length(reason),0) not between 1 and 180 or coalesce(p->>'quantity','') !~ '^[0-9]{1,10}([.][0-9]{1,3})?$'
    or coalesce(p->>'version','') !~ '^[0-9]{1,18}$' or p->>'request' is null then raise exception 'Check the entry and reference';end if;
  rid:=(p->>'request')::uuid;
  n:=(p->>'quantity')::numeric;
  select * into s from fleet_bag.stock where city=p->>'city' and sku=p->>'sku' for update;
  if not found then raise exception 'Stock row not found';end if;
  select * into old from fleet_bag.adjustments where request=rid;
  if found then
    if old.city<>s.city or old.sku<>s.sku or old.operator<>who or old.action<>mode or old.ref<>reason or
      n<>(case mode when 'Set target' then old.target when 'Set in transit' then old.incoming when 'Stock count' then old.balance else old.balance-old.before_qty end)
      then raise exception 'Request mismatch';end if;
    return jsonb_build_object('balance',old.balance,'repeat',true);
  end if;
  if s.version<>(p->>'version')::bigint then raise exception 'Stock changed. Refresh before saving.';end if;
  if not s.fractional and n<>trunc(n) then raise exception 'Use whole units';end if;
  b:=s.qty; transit:=s.incoming; goal:=s.target;
  if mode in ('Receive','Receive shipment') then
    if n<=0 then raise exception 'Receipt must be positive';end if;
    b:=b+n;
    if mode='Receive shipment' then transit:=transit-n;end if;
  elsif mode='Stock count' then b:=n;
  elsif mode='Set in transit' then transit:=n;
  else goal:=n;end if;
  if transit<0 or b<0 then raise exception 'Check stock count and outstanding transit';end if;
  update fleet_bag.stock set qty=b,incoming=transit,target=goal,version=version+1 where city=s.city and sku=s.sku;
  insert into fleet_bag.adjustments(request,operator,city,sku,action,before_qty,balance,before_incoming,incoming,before_target,target,ref)
   values(rid,who,s.city,s.sku,mode,s.qty,b,s.incoming,transit,s.target,goal,reason);
  return jsonb_build_object('balance',b);
end $$;
create function public.fleet_stock_console(p jsonb) returns jsonb language sql security invoker set search_path='' as $$select fleet_bag.console(p)$$;
revoke all on function fleet_bag.console(jsonb),public.fleet_stock_console(jsonb) from public;
grant execute on function fleet_bag.console(jsonb),public.fleet_stock_console(jsonb) to anon,authenticated;
notify pgrst,'reload schema';
