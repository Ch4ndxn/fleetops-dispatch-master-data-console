import {PGlite} from '@electric-sql/pglite'
import {readFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const db=new PGlite()
await db.exec(`create role anon;create role authenticated;
create table technicians(id text,employee_id text,city text,status text);
create table tickets(ticket_id text,assigned_technician_id text,vehicle_number text,center_name text,status text);
insert into technicians values('a','E','Haryana','Active'),('b','F','Delhi','Active');
insert into tickets values('T','a','V','DC','In Progess'),('U','b','V2','DC2','Open');`)
await db.exec(readFileSync('supabase/shared_bag.sql','utf8'))
await db.exec(`insert into fleet_bag.stock values('Delhi NCR','X','Tube',3,false,0);
insert into fleet_bag.devices values ('E','a',sha256('abc'),null),('F','b',sha256('def'),null);set role anon;`)
const base={employee:'E',device:crypto.randomUUID()}
const call=async x=>(await db.query('select public.fleet_bag($1) as result',[JSON.stringify(x)])).rows[0].result
assert.equal((await call(base)).city,'Delhi NCR')
const input={...base,code:'abc',ticket:'T',qty:'2',warranty:'Yes',version:0,sku:'X',request:crypto.randomUUID()}
for(const change of [{qty:0},{qty:4},{qty:1.5},{ticket:'U'},{code:'bad'}])assert.ok((await call({...input,...change})).error)
assert.ok((await call(input)).message)
assert.match((await call(input)).message,/Already/)
assert.ok((await call({...input,device:crypto.randomUUID()})).error)
const other={...input,employee:'F',code:'def',ticket:'U',qty:1,request:crypto.randomUUID()}
assert.ok((await call(other)).error)
assert.equal((await call(base)).parts[0].qty,'1')
assert.ok((await call({...other,version:1})).message)
assert.equal((await call(base)).parts[0].qty,'0')
await assert.rejects(db.query('select * from fleet_bag.stock'))
console.log('PASS: assignment, pairing, city, retries, quantity and two technicians')
await assert.rejects(db.query("select public.fleet_bag_sync('{}')"))
await db.exec("reset role;insert into fleet_bag.sync_key values(sha256('xyz'));set role anon;")
const sync=async p=>(await db.query("select public.fleet_bag_sync($1) as data",[JSON.stringify({key:"xyz",...p})])).rows[0].data
assert.equal((await sync({})).logs.length,2)
await assert.rejects(sync({balances:[["Delhi NCR","X",5,0]]}))
assert.ok((await sync({balances:[["Delhi NCR","X",5,2]]})).saved)
console.log("PASS: authenticated reconciliation and stale-version guard")
await db.exec('reset role')
await db.exec(readFileSync('supabase/inventory_database.sql','utf8'))
await db.exec("insert into fleet_bag.managers values(sha256('test'),'Dispatch');set role anon")
const api=async p=>(await db.query('select public.fleet_stock_console($1) as result',[JSON.stringify({key:'test',city:'Delhi NCR',sku:'X',ref:'PO',request:crypto.randomUUID(),...p})])).rows[0].result
await assert.rejects(sync({}))
await assert.rejects(api({action:'read',key:'bad'}))
const row=async()=> (await api({action:'read'})).rows[0]
assert.equal((await row()).hand,5)
const receive={request:crypto.randomUUID(),action:'Receive',quantity:2,version:(await row()).version}
await api(receive)
assert.equal((await api(receive)).repeat,true)
assert.equal((await call(base)).parts[0].qty,'7')
await assert.rejects(api({...receive,request:crypto.randomUUID()}))
await assert.rejects(api({...receive,quantity:3}))
for(const [action,quantity] of [['Set in transit',3],['Receive shipment',2],['Set target',12],['Stock count',8]])await api({action,quantity,version:(await row()).version})
assert.equal((await row()).incoming,1)
assert.equal((await row()).target,12)
assert.equal((await row()).hand,8)
assert.ok((await call({...input,request:crypto.randomUUID(),version:(await row()).version})).message)
assert.equal((await row()).hand,6)
assert.equal((await api({action:'history'})).length,8)
await assert.rejects(api({action:'Receive shipment',quantity:2,version:(await row()).version}))
await assert.rejects(db.query('select * from fleet_bag.managers'))
console.log('PASS: shared balances, adjustment audit, conflicts, receipts, disabling old sync')
await db.close()
