begin;
-- Run against an isolated test database after loading session_admin.sql, before provisioning.
insert into fleet_shift.admin_gate(digest) values(sha256(convert_to(repeat('x',32),'UTF8')));
do $$
declare e text:='__test_session_'||gen_random_uuid();a bytea:=sha256(convert_to(e||'A','UTF8'));b bytea:=sha256(convert_to(e||'B','UTF8'));code text:=repeat('x',32);name_a text:=encode(sha256(a),'hex');name_b text:=encode(sha256(b),'hex');
begin
 begin perform public.fleet_session_admin('badcode');raise exception 'invalid code accepted';exception when insufficient_privilege then null;end;
 insert into fleet_shift.latest(reader,writer,employee_id,lat,lng,fix_at,battery) values(a,b,e,1,1,now()-interval '20 seconds',22),(b,a,e,2,2,now(),55);
 perform public.fleet_session_admin(code,'primary',name_a,e);
 if (select battery from public.fleet_open_latest() where employee_id=e) is distinct from 22 then raise exception 'pin failed';end if;
 perform public.fleet_session_admin(code,'auto',name_a,e);
 if (select battery from public.fleet_open_latest() where employee_id=e) is distinct from 55 then raise exception 'auto failed';end if;
 perform public.fleet_session_admin(code,'primary',name_b,e);
 perform public.fleet_session_admin(code,'terminate',name_a,e);
 delete from fleet_shift.latest where reader=a;
 insert into fleet_shift.latest(reader,writer,employee_id) values(a,b,e);
 if found then raise exception 'retired key reconnected';end if;
 if not exists(select from fleet_shift.chosen where reader=b) then raise exception 'wrong session ended';end if;
 perform public.fleet_session_admin(code,'terminate',name_b,e);
 if exists(select from fleet_shift.chosen where reader=b) then raise exception 'stale primary';end if;
end $$;
select 'passed' test;
rollback;