create schema fleet_bag;
revoke all on schema fleet_bag from public,anon,authenticated;
grant usage on schema fleet_bag to anon,authenticated;
create table fleet_bag.stock(city text,sku text,name text not null,qty numeric(14,3) not null, fractional boolean not null,version bigint not null default 0,primary key(city,sku));
create table fleet_bag.devices(employee text primary key,tech_id text not null,activation bytea,device bytea);
create table fleet_bag.usage_log(request uuid primary key,employee text not null,ticket text not null,vehicle text,centre text,city text not null,sku text not null,qty numeric(14,3) not null check(qty>0),balance numeric not null check(balance>=0),warranty text not null,note text,used_at timestamptz default now(),foreign key(city,sku) references fleet_bag.stock);
create index bag_usage_employee on fleet_bag.usage_log(employee,used_at desc);
create table fleet_bag.sync_key(digest bytea primary key);
revoke all on all tables in schema fleet_bag from public,anon,authenticated;
alter table fleet_bag.stock enable row level security;
alter table fleet_bag.devices enable row level security;
alter table fleet_bag.usage_log enable row level security;
alter table fleet_bag.sync_key enable row level security;

create function fleet_bag.handle(p jsonb) returns jsonb language plpgsql security definer set search_path='' as $$
declare
 e text:=p->>'employee'; dev bytea:=sha256(convert_to(p->>'device','UTF8'));
 d fleet_bag.devices%rowtype; s fleet_bag.stock%rowtype; prior fleet_bag.usage_log%rowtype;
 c text; job public.tickets%rowtype; n numeric; rid uuid;
begin
 if coalesce(length(p->>'device'),0)<>36 then return jsonb_build_object('error','Invalid device');end if;
 select * into d from fleet_bag.devices where employee=e for update;
 select case lower(trim(city)) when 'haryana' then 'Delhi NCR' when 'delhi' then 'Delhi NCR'
  when 'gurugram' then 'Delhi NCR' when 'gurgaon' then 'Delhi NCR' when 'noida' then 'Delhi NCR'
  when 'faridabad' then 'Delhi NCR' when 'ghaziabad' then 'Delhi NCR' when 'bengaluru' then 'Bangalore'
  else trim(city) end into c from public.technicians where employee_id=e and id=d.tech_id and status='Active';
 if c is null or not exists(select from fleet_bag.stock where city=c) then
   return jsonb_build_object('error','Ask dispatch to map your employee ID and stock city.');end if;
 if not(p?'request') then
  return jsonb_build_object('city',c,'paired',coalesce(dev=d.device,false),
   'parts',(select jsonb_agg(to_jsonb(a) order by a.name) from
      (select sku,name,trim_scale(qty)::text qty,fractional,version from fleet_bag.stock where city=c)a),
   'jobs',(select jsonb_agg(jsonb_build_object('ticket',ticket_id,'vehicle',vehicle_number,'center',center_name) order by ticket_id)
      from public.tickets where assigned_technician_id=d.tech_id and lower(trim(status)) in ('assigned','open','in progress','in progess','pending spares','paused')),
   'recent',case when dev=d.device then (select jsonb_agg(jsonb_build_object('line',a.line)) from
      (select ticket||' · '||sku||' × '||trim_scale(qty)::text as line from fleet_bag.usage_log where employee=e order by used_at desc limit 10)a) end);
 end if;
 if d.device is null then
  if d.activation is null or d.activation is distinct from sha256(convert_to(p->>'code','UTF8')) then
    return jsonb_build_object('error','Enter your stock code from dispatch.');end if;
 elsif d.device<>dev then return jsonb_build_object('error','Stock access is paired to another phone. Contact dispatch.');end if;
 rid:=(p->>'request')::uuid;
 if rid is null or coalesce(p->>'qty','') !~ '^[0-9]{1,9}([.][0-9]{1,3})?$' or coalesce(p->>'warranty','') not in ('Yes','No')
 or coalesce(p->>'version','') !~ '^[0-9]{1,18}$' then return jsonb_build_object('error','Check quantity and warranty.');end if;
 n:=(p->>'qty')::numeric;
 select * into prior from fleet_bag.usage_log where request=rid;
 if found then
  if prior.employee=e and prior.sku=p->>'sku' and prior.ticket=p->>'ticket' and prior.qty=n then
   return jsonb_build_object('message','Already recorded. No second deduction.');end if;
  return jsonb_build_object('error','Request mismatch.');
 end if;
 select * into job from public.tickets where ticket_id=p->>'ticket' and assigned_technician_id=d.tech_id
   and lower(trim(status)) in ('assigned','open','in progress','in progess','pending spares','paused') for share;
 if not found then return jsonb_build_object('error','Ticket is closed or reassigned. Refresh.');end if;
 select * into s from fleet_bag.stock where city=c and sku=p->>'sku' for update;
 if not found or s.version<>(p->>'version')::bigint then return jsonb_build_object('error','Stock changed. Cancel and refresh.');end if;
 if n<=0 or n>s.qty or (not s.fractional and n<>trunc(n)) then return jsonb_build_object('error','Invalid quantity or insufficient stock.');end if;
 update fleet_bag.stock set qty=qty-n,version=version+1 where city=c and sku=s.sku;
 insert into fleet_bag.usage_log(request,employee,ticket,vehicle,centre,city,sku,qty,balance,warranty,note)
 values(rid,e,job.ticket_id,job.vehicle_number,job.center_name,c,s.sku,n,s.qty-n,p->>'warranty',left(p->>'note',160));
 update fleet_bag.devices set activation=null,device=dev where employee=e;
 return jsonb_build_object('message',job.ticket_id||' · Used '||n||' · Remaining '||trim_scale(s.qty-n));
end $$;
create function public.fleet_bag(p jsonb) returns jsonb language sql security invoker set search_path='' as $$select fleet_bag.handle(p)$$;
revoke all on function fleet_bag.handle(jsonb),public.fleet_bag(jsonb) from public;
grant execute on function fleet_bag.handle(jsonb),public.fleet_bag(jsonb) to anon,authenticated;
notify pgrst,'reload schema';

-- Private reconciliation bridge. Only the operator's standalone script holds the sync secret.
create function fleet_bag.bridge(p jsonb) returns jsonb language plpgsql security definer set search_path='' as $$
declare a jsonb; r record;
begin
 if not exists(select from fleet_bag.sync_key where digest=sha256(convert_to(p->>'key','UTF8'))) then
   raise insufficient_privilege using message='Invalid stock sync key';
 end if;
 if p?'balances' then
   if jsonb_array_length(p->'balances')<>(select count(*) from fleet_bag.stock) then raise exception 'Incomplete stock matrix';end if;
   for r in select * from fleet_bag.stock order by city,sku for update loop
      select j into strict a from jsonb_array_elements(p->'balances') j where j->>0=r.city and j->>1=r.sku;
      if (a->>3)::bigint is distinct from r.version then raise exception 'Concurrent consumption. Retry sync.';end if;
      if jsonb_typeof(a->2)<>'number' or (not r.fractional and mod((a->>2)::numeric,1)<>0) then raise exception 'Check sheet quantities';end if;
      if r.qty<>(a->>2)::numeric then
        update fleet_bag.stock set qty=(a->>2)::numeric,version=version+1 where city=r.city and sku=r.sku;
      end if;
   end loop;
   return '{"saved":true}'::jsonb;
 end if;
 return jsonb_build_object('versions',(select jsonb_agg(jsonb_build_array(city,sku,version)) from fleet_bag.stock),
 'logs',(select coalesce(jsonb_agg(to_jsonb(u) order by used_at),'[]'::jsonb) from fleet_bag.usage_log u));
end $$;
create function public.fleet_bag_sync(p jsonb) returns jsonb language sql security invoker set search_path='' as $$select fleet_bag.bridge(p)$$;
revoke all on function fleet_bag.bridge(jsonb),public.fleet_bag_sync(jsonb) from public;
grant execute on function fleet_bag.bridge(jsonb),public.fleet_bag_sync(jsonb) to anon,authenticated;
notify pgrst,'reload schema';
