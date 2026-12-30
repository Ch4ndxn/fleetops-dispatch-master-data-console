import { PGlite } from '@electric-sql/pglite'
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
const db=new PGlite()
const uid='11111111-1111-1111-1111-111111111111'
await db.exec(`create role anon; create role authenticated; create schema auth;
create table auth.users(id uuid primary key); insert into auth.users values ('${uid}');
create function auth.uid() returns uuid language sql as $$select '${uid}'::uuid$$;
create table technicians(employee_id text,status text);
insert into technicians values ('T1','Active'); grant select on technicians to anon,authenticated;`)
for(const file of ['shift_sharing','shift_monitor_v2'])await db.exec(readFileSync('supabase/'+file+'.sql','utf8'))
const q=async s=>(await db.query(s)).rows[0]
const read="select fleet_monitor_read('T1') as rows"
const keys="repeat('a',32),repeat('b',32),'T1'"
const stamp=Date.now()-180000
const write=t=>"select fleet_monitor_write("+keys+","+stamp+",'{\"gps\":true}',19,false,23,84,10,"+t+") as ok"
await db.exec('set role anon')
await assert.rejects(q(read),/permission denied/)
assert.equal((await q(write(stamp))).ok,true)
assert.equal((await q(write(stamp+10000))).ok,true)
assert.equal((await q(write(stamp+90000))).ok,true)
await assert.rejects(q(write(stamp+80000).replace("'b'","'c'")),/row-level security/)
assert.equal((await q("select * from fleet_share_read(repeat('a',32))")).health,undefined)
await db.exec('set role authenticated')
await assert.rejects(q(read),/Dispatcher access/)
await db.exec("reset role;insert into fleet_shift.dispatchers values ('"+uid+"');set role authenticated")
const row=(await q(read)).rows[0]
assert.equal(row.trail.length,2)
assert.equal(row.health.gps,true)
assert.equal(row.writer,undefined)
assert.equal((await q('select fleet_monitor_read() as rows')).rows[0].trail,null)
await db.exec("set role anon; select fleet_share_write("+keys+",p_end=>true); set role authenticated")
assert.deepEqual((await q(read)).rows,[])
await db.exec('reset role')
assert.deepEqual((await q('select trail from fleet_shift.latest')).trail,[])
await db.close()
console.log('Shift access, sampling, compatibility and end-of-shift cleanup passed')
