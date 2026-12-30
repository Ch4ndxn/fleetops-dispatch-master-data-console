create table fleet_bag.carry(
 employee text,city text,sku text,qty numeric(14,3) not null check(qty>=0),
 primary key(employee,city,sku),foreign key(city,sku) references fleet_bag.stock);
create table fleet_bag.carry_log(
 request uuid primary key,employee text not null,city text not null,sku text not null,
 action text not null check(action in ('Add','Consume','Return')),qty numeric(14,3) not null check(qty>0),
 bag_after numeric not null check(bag_after>=0),city_after numeric not null,
 ticket text,note text,at timestamptz not null default now());
create index carry_latest on fleet_bag.carry_log(employee,at desc);
alter table fleet_bag.carry enable row level security;
alter table fleet_bag.carry_log enable row level security;
revoke all on fleet_bag.carry,fleet_bag.carry_log from public,anon,authenticated;
create table fleet_bag.phones(
 id uuid primary key default gen_random_uuid(),tech_id text not null, employee text not null,digest bytea not null,
 requested_at timestamptz not null default now(),approved_at timestamptz,approved_by uuid,
 unique(tech_id,employee,digest));
alter table fleet_bag.phones enable row level security;
revoke all on fleet_bag.phones from public,anon,authenticated;
create table fleet_bag.staff(email text primary key);
alter table fleet_bag.staff enable row level security;
revoke all on fleet_bag.staff from public,anon,authenticated;
create function fleet_bag.staff_member() returns boolean language sql security definer stable set search_path='' as $$
 select exists(select 1 from auth.users u join fleet_bag.staff s on lower(u.email)=s.email
  where u.id=auth.uid() and u.email_confirmed_at is not null and u.deleted_at is null
  and (u.banned_until is null or u.banned_until<now()))
$$;
revoke all on function fleet_bag.staff_member() from public,anon,authenticated;
create function fleet_bag.carry_action(p jsonb) returns jsonb language plpgsql security definer set search_path='' as $$
declare
 device_hash bytea; phone fleet_bag.phones%rowtype;
 e text:=p->>'employee'; c text; tech text; act text:=p->>'action'; rid uuid;
 n numeric; held numeric; after_city numeric; after_bag numeric;
 s fleet_bag.stock%rowtype; prior fleet_bag.carry_log%rowtype; job public.tickets%rowtype;
begin
 select id,case lower(trim(city)) when 'haryana' then 'Delhi NCR' when 'delhi' then 'Delhi NCR'
  when 'gurugram' then 'Delhi NCR' when 'gurgaon' then 'Delhi NCR' when 'noida' then 'Delhi NCR'
  when 'faridabad' then 'Delhi NCR' when 'ghaziabad' then 'Delhi NCR' when 'bengaluru' then 'Bangalore'
  else trim(city) end into tech,c from public.technicians where employee_id=e and status='Active';
 if tech is null or not exists(select from fleet_bag.stock where city=c)
 then return jsonb_build_object('error','Check active technician and stock city.');end if;
 if act='summary' then return jsonb_build_object('count',(select count(*) from fleet_bag.carry where employee=e and city=c and qty>0));end if;
 if coalesce(p->>'device','') !~ '^[a-f0-9-]{36}$' then return jsonb_build_object('error','Refresh device registration.');end if;
 device_hash:=sha256(convert_to(p->>'device','UTF8'));
 if act='enrol' and not (p?'request') then
   perform pg_advisory_xact_lock(hashtextextended(tech,12));
   if (select count(*) from fleet_bag.phones where tech_id=tech and requested_at>now()-interval '1 hour')>=5
    then return jsonb_build_object('error','Too many requests. Try again later.');end if;
   insert into fleet_bag.phones(tech_id,employee,digest) values(tech,e,device_hash) on conflict do nothing;
 end if;
 select * into phone from fleet_bag.phones where employee=e and tech_id=tech and digest=device_hash for share;
 if not(p?'request') then
  return jsonb_build_object('city',c,'approved',phone.approved_at is not null,'reference',coalesce(upper(left(phone.id::text,8)),''),
   'parts',(select jsonb_agg(jsonb_build_object('sku',t.sku,'name',t.name,'qty',trim_scale(t.qty)::text,
       'bag',trim_scale(coalesce(b.qty,0))::text,'fractional',t.fractional,'version',t.version) order by t.name)
       from fleet_bag.stock t left join fleet_bag.carry b on b.employee=e and b.city=t.city and b.sku=t.sku where t.city=c),
   'jobs',(select jsonb_agg(jsonb_build_object('ticket',ticket_id,'vehicle',vehicle_number,'center',center_name) order by ticket_id)
      from public.tickets where phone.approved_at is not null and assigned_technician_id=tech and lower(trim(status)) in ('assigned','open','in progress','in progess','pending spares','paused')),
   'recent',case when phone.approved_at is not null then (select jsonb_agg(jsonb_build_object('line',a.line)) from
      (select concat_ws(' · ',action,ticket,sku,trim_scale(qty)::text||' units',to_char(at at time zone 'Asia/Kolkata','DD Mon HH24:MI')) as line
       from fleet_bag.carry_log where employee=e order by at desc limit 10)a) end);
 end if;
 if phone.approved_at is null then return jsonb_build_object('error','Phone approval required.');end if;
 if coalesce(act,'') not in ('Add','Consume','Return') or p->>'request' is null or coalesce(p->>'qty','') !~ '^[0-9]{1,9}([.][0-9]{1,3})?$'
 or coalesce(p->>'version','') !~ '^[0-9]{1,18}$' then return jsonb_build_object('error','Check action and quantity.');end if;
 rid:=(p->>'request')::uuid;
 n:=(p->>'qty')::numeric;
 select * into s from fleet_bag.stock where city=c and sku=p->>'sku' for update;
 if not found then return jsonb_build_object('error','Part unavailable in this city.');end if;
 select * into prior from fleet_bag.carry_log where request=rid;
 if found then
  if prior.employee=e and prior.sku=s.sku and prior.city=c and prior.action=act and prior.qty=n
   and (act<>'Consume' or prior.ticket=p->>'ticket') then return jsonb_build_object('message','Already recorded. Balances refreshed.');end if;
  return jsonb_build_object('error','Request mismatch.');
 end if;
 if s.version<>(p->>'version')::bigint then return jsonb_build_object('error','Stock changed. Cancel and refresh.');end if;
 if n<=0 or (not s.fractional and n<>trunc(n)) then return jsonb_build_object('error','Check quantity.');end if;
 select qty into held from fleet_bag.carry where employee=e and city=c and sku=s.sku for update;
 held:=coalesce(held,0);
 after_city:=s.qty+case act when 'Add' then -n when 'Return' then n else 0 end;
 after_bag:=held+case act when 'Add' then n else -n end;
 if (act='Add' and after_city<0) or after_bag<0 then return jsonb_build_object('error','Insufficient stock. Cancel and refresh.');end if;
 if act='Consume' then
   if coalesce(p->>'warranty','') not in ('Yes','No') then return jsonb_build_object('error','Select warranty status.');end if;
   select * into job from public.tickets where ticket_id=p->>'ticket' and assigned_technician_id=tech
    and lower(trim(status)) in ('assigned','open','in progress','in progess','pending spares','paused') for share;
   if not found then return jsonb_build_object('error','Select your open ticket.');end if;
   if s.qty<0 then return jsonb_build_object('error','Dispatch must verify the negative city balance first.');end if;
   insert into fleet_bag.usage_log(request,employee,ticket,vehicle,centre,city,sku,qty,balance,warranty,note)
    values(rid,e,job.ticket_id,job.vehicle_number,job.center_name,c,s.sku,n,s.qty,p->>'warranty',left(p->>'note',160));
 end if;
 update fleet_bag.stock set qty=after_city,version=version+1 where city=c and sku=s.sku;
 insert into fleet_bag.carry(employee,city,sku,qty) values(e,c,s.sku,after_bag)
 on conflict(employee,city,sku) do update set qty=excluded.qty;
 insert into fleet_bag.carry_log(request,employee,city,sku,action,qty,bag_after,city_after,ticket,note)
 values(rid,e,c,s.sku,act,n,after_bag,after_city,job.ticket_id,left(p->>'note',160));
 return jsonb_build_object('message',act||' saved · City '||trim_scale(after_city)||' · My bag '||trim_scale(after_bag));
end $$;
-- Do not allow previous app versions to spend directly from city quantities.
revoke execute on function public.fleet_bag(jsonb),fleet_bag.handle(jsonb) from anon,authenticated,public;
create function public.fleet_carry(p jsonb) returns jsonb language sql security invoker set search_path='' as $$select fleet_bag.carry_action(p)$$;
revoke all on function fleet_bag.carry_action(jsonb),public.fleet_carry(jsonb) from public;
grant execute on function fleet_bag.carry_action(jsonb),public.fleet_carry(jsonb) to anon,authenticated;
notify pgrst,'reload schema';

create or replace function fleet_bag.console(p jsonb) returns jsonb language plpgsql security definer set search_path='' as $$
declare who text; mode text:=p->>'action'; s fleet_bag.stock%rowtype; old fleet_bag.adjustments%rowtype;
  n numeric; b numeric; transit numeric; goal numeric; rid uuid; reason text:=trim(p->>'ref');
begin
  if fleet_bag.staff_member() then who:='Staff '||auth.uid()::text;end if;
  if mode is distinct from 'read' and who is null then raise insufficient_privilege using message='Sign in with an approved staff account';end if;
  if mode='phones' then
    return coalesce((select jsonb_agg(jsonb_build_object('id',ph.id,'employee',ph.employee,'name',t.name,'city',t.city,
     'requested',ph.requested_at,'approved',ph.approved_at) order by ph.requested_at desc) from fleet_bag.phones ph
     join public.technicians t on t.id=ph.tech_id and t.employee_id=ph.employee where t.status='Active'),'[]'::jsonb);
  elsif mode='approve' then
    update fleet_bag.phones set approved_at=now(),approved_by=auth.uid() where id=(p->>'id')::uuid and approved_at is null;
    return jsonb_build_object('changed',found);
  elsif mode='remove' then
    delete from fleet_bag.phones where id=(p->>'id')::uuid;
    return jsonb_build_object('changed',found);
  elsif mode='bags' then
    return coalesce((select jsonb_agg(jsonb_build_object('employee',b.employee,'name',t.name,'sku',b.sku,'part',st.name,'city',b.city,'held',b.qty)
     order by b.city,t.name,st.name) from fleet_bag.carry b left join public.technicians t on t.employee_id=b.employee
     join fleet_bag.stock st on st.city=b.city and st.sku=b.sku where b.qty>0),'[]'::jsonb);
  end if;
  if mode='read' then
    return jsonb_build_object('at',now(),'staff',who is not null,
    'sync',(select jsonb_build_object('last',last_success,'failed',error is not null,'ignored',ignored) from fleet_source.status),
    'rows',(select jsonb_agg(jsonb_build_object(
      'city',t.city,'code',t.sku,'name',t.name,'hand',t.qty,'target',t.target,'incoming',t.incoming,
      'carried',coalesce(b.held,0),'used',coalesce(u.used,0),'version',t.version,'fractional',t.fractional,
      'issue',case when t.qty<0 then 'Check negative balance' else '' end) order by t.city,t.name)
      from fleet_bag.stock t left join (select city,sku,sum(qty) held from fleet_bag.carry group by city,sku) b using(city,sku) left join
       (select city,sku,sum(qty) used from fleet_bag.usage_log where used_at>=now()-interval '30 days' group by city,sku) u using(city,sku)));
  elsif mode='history' then
    return coalesce((select jsonb_agg(to_jsonb(h) order by h.at desc) from (
     select * from (
      select used_at as at,city,sku,employee as actor,'Consumed from bag' as event,0::numeric as delta,balance,
         concat_ws(' · ',trim_scale(qty)||' used',ticket,vehicle,centre,'Warranty '||warranty,nullif(note,'')) as details from fleet_bag.usage_log
      union all
      select at,city,sku,employee,case action when 'Add' then 'To bag' else 'Returned' end,
       case action when 'Add' then -qty else qty end,city_after,concat_ws(' · ','Bag balance '||trim_scale(bag_after),note)
       from fleet_bag.carry_log where action<>'Consume'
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

notify pgrst,'reload schema';
-- Older clients keep browsing until updated. Only the new bag flow can deduct.
create function fleet_bag.legacy_read(p jsonb) returns jsonb language sql security definer set search_path='' as $$
 select case when p?'request' then jsonb_build_object('error','Update FleetOps Technician to 1.0.7 for My bag.')
 else fleet_bag.handle(p) end
$$;
create or replace function public.fleet_bag(p jsonb) returns jsonb language sql security invoker set search_path='' as $$select fleet_bag.legacy_read(p)$$;
revoke all on function fleet_bag.legacy_read(jsonb),public.fleet_bag(jsonb) from public;
grant execute on function fleet_bag.legacy_read(jsonb),public.fleet_bag(jsonb) to anon,authenticated;
notify pgrst,'reload schema';
