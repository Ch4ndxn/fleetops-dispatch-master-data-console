-- Disposable CI database only
begin;
create role anon;
create role authenticated;
create schema auth;
create table auth.users(id uuid, email text, email_confirmed_at timestamptz);
create function auth.uid() returns uuid language sql as $$select current_setting('test.uid')::uuid$$;
\ir ../supabase/fleet_ota_110.sql
insert into auth.users values ('00000000-0000-0000-0000-000000000001','admin@example.org',now());
insert into public.fleet_ota_admins values ('admin@example.org');
set role anon;
select public.fleet_ota_report('00000000-0000-0000-0000-000000000002','A',11,'1.0.10');
select public.fleet_ota_report('00000000-0000-0000-0000-000000000002','A',12,'1.0.11');
do $$begin
 if has_table_privilege('anon','public.fleet_ota_devices','SELECT') or has_table_privilege('anon','public.fleet_ota_policy','UPDATE') then raise exception 'anon access'; end if;
end$$;
set role authenticated;
set test.uid='00000000-0000-0000-0000-000000000003';
do $$begin
 if exists(select 1 from public.fleet_ota_devices) then raise exception 'report exposed'; end if;
 begin
  insert into public.fleet_ota_policy(code,version,minimum_code,sha256) values(12,'1.0.11',1,repeat('a',64));
  raise exception 'unapproved user can publish';
 exception when insufficient_privilege then null;
 end;
end$$;
set test.uid='00000000-0000-0000-0000-000000000001';
insert into public.fleet_ota_policy(code,version,minimum_code,sha256) values(12,'1.0.11',1,repeat('a',64));
update public.fleet_ota_policy set minimum_code=12;
do $$begin
 if (select count(*) from public.fleet_ota_devices where build_code=12)<>1 then raise exception 'version reporting'; end if;
end$$;
set role anon;
do $$begin
 if (select count(*) from public.fleet_ota_policy where minimum_code=12)<>1 then raise exception 'mandatory'; end if;
end$$;
rollback;
