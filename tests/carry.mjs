import {PGlite} from '@electric-sql/pglite'
import {readFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const db=new PGlite()
const sql=f=>readFileSync('supabase/'+f+'.sql','utf8')
await db.exec(`create schema auth;create table auth.users(id uuid,email text,email_confirmed_at timestamptz,deleted_at timestamptz,banned_until timestamptz);
create function auth.uid() returns uuid language sql as $$select nullif(current_setting('test.uid',true),'')::uuid$$;
create schema fleet_source;create table fleet_source.status(last_success timestamptz,error text,ignored int);
create role anon;create role authenticated;
create table technicians(id text,employee_id text,city text,status text);
alter table technicians add column name text;
create table tickets(ticket_id text,assigned_technician_id text,vehicle_number text,center_name text,status text);
insert into technicians values('a','E','Haryana','Active'),('b','F','Delhi','Active');
insert into tickets values('T','a','V','DC','In Progess'),('U','b','V2','DC2','Open');`)
for(const f of ['shared_bag','inventory_database','carry'])await db.exec(sql(f))
await db.exec(`insert into fleet_bag.stock(city,sku,name,qty,fractional) values('Delhi NCR','AA','Tube',3,false);set role anon;`)
const device=crypto.randomUUID()
const call=async p=>(await db.query('select public.fleet_carry($1) as data',[JSON.stringify({device,employee:'E',...p})])).rows[0].data
const add={request:crypto.randomUUID(),version:0,qty:3,sku:'AA',action:'Add'}
const web=async p=>(await db.query('select public.fleet_stock_console($1) as result',[JSON.stringify(p)])).rows[0].result
assert.equal((await web({action:'read'})).staff,false)
await assert.rejects(web({action:'Stock count'}))
await assert.rejects(web({action:'approve'}))
assert.ok((await call(add)).error)
await call({action:'enrol'})
await call({employee:'F',action:'enrol'})
await db.exec("reset role;insert into auth.users values ('11111111-1111-1111-1111-111111111111','test@example.com',now(),null,null);insert into fleet_bag.staff values('test@example.com');set role authenticated;set test.uid='11111111-1111-1111-1111-111111111111'")
assert.equal((await web({action:'read'})).staff,true)
const phones=await web({action:'phones'})
for(const phone of phones)await web({action:'approve',id:phone.id})
assert.ok((await call({...add,device:crypto.randomUUID()})).error)
assert.ok((await call(add)).message)
assert.equal((await web({action:'bags'}))[0].held,3)
assert.equal((await web({action:'read'})).rows[0].carried,3)
assert.match((await call(add)).message,/Already/)
const op=async p=>call({...add,request:crypto.randomUUID(),...p})
assert.ok((await op({employee:'F'})).error)
assert.ok((await op({employee:'F',version:1,qty:1})).error)
const consume={version:1,action:'Consume',qty:2,warranty:'Yes',ticket:'T'}
assert.ok((await op({...consume,ticket:'U'})).error)
assert.ok((await op(consume)).message)
const stock=async()=> (await call({})).parts[0]
assert.equal((await stock()).qty,'0')
assert.equal((await stock()).bag,'1')
assert.ok((await op({action:'Return',qty:2,version:2})).error)
assert.ok((await op({action:'Return',qty:1,version:2})).message)
assert.equal((await stock()).qty,'1')
assert.equal((await stock()).bag,'0')
assert.equal((await call({action:'summary'})).count,0)
console.log('PASS pickup, duplicate, contention, assigned consumption, returns')
assert.equal((await web({action:'history'})).length,3)
await web({action:'Stock count',sku:'AA',quantity:8,city:'Delhi NCR',version:3,ref:'stock check',request:crypto.randomUUID()})
assert.equal((await stock()).qty,'8')
await web({action:'remove',id:phones.find(f=>f.employee==='E').id})
assert.ok((await call({...add,version:4,request:crypto.randomUUID()})).error)
console.log('PASS: public read, staff-only writes, approved device binding, rejection and revocation')
await db.close()
