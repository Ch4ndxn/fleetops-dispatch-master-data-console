-- Isolated Postgres fixture only
begin;
create role anon;
create role authenticated;
create schema fleet_bag;
grant usage on schema fleet_bag to anon,authenticated;
create table public.technicians(id text,employee_id text,name text,city text,status text);
create table fleet_bag.phones(id uuid primary key,tech_id text,employee text,approved_at timestamptz);
insert into public.technicians values('t1','E1','Test','Delhi','Active');
insert into fleet_bag.phones values('abcdef12-1111-2222-3333-000000000001','t1','E1',null);
\ir ../supabase/phone_approval.sql
insert into fleet_bag.approval_codes(supervisor,digest,expires_at,revoked_at) values
 ('demo',sha256(convert_to(repeat('a',32),'UTF8')),now()+interval '1 day',null),
 ('old',sha256(convert_to(repeat('b',32),'UTF8')),now()-interval '1 day',null),
 ('revoked',sha256(convert_to(repeat('c',32),'UTF8')),now()+interval '1 day',now());
set role anon;
do $$declare r jsonb; k text; begin
 if has_table_privilege('anon','fleet_bag.approval_codes','SELECT') or has_table_privilege('anon','fleet_bag.phones','UPDATE') then raise exception 'direct access'; end if;
 foreach k in array array['b','c','d'] loop
  if not (public.fleet_approve_reference('abcdef12',repeat(k,32))?'error') then raise exception 'invalid secret accepted'; end if;
 end loop;
 r:=public.fleet_approve_reference('ABCDEF12',repeat('a',32));
 if (r->>'employee') is distinct from 'E1' then raise exception 'preview'; end if;
 if not (public.fleet_approve_reference('ABCDEF12',repeat('a',32),gen_random_uuid())?'error') then raise exception 'wrong device'; end if;
 if public.fleet_approve_reference('ABCDEF12',repeat('a',32),(r->>'id')::uuid)->>'approved' is distinct from 'true' then raise exception 'approval'; end if;
 if not (public.fleet_approve_reference('ABCDEF12',repeat('a',32),(r->>'id')::uuid)?'error') then raise exception 'duplicate approval'; end if;
end $$;
reset role;
do $$begin
 if (select count(*) from fleet_bag.approval_log)<>1 or (select count(*) from fleet_bag.phones where approved_at is not null)<>1 then raise exception 'audit'; end if;
end$$;
rollback;
