import {PGlite} from '@electric-sql/pglite'
import {readFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const db=new PGlite()
const sql=readFileSync('supabase/vendor_pull.sql','utf8')
await db.exec(`create schema fleet_bag;create schema fleet_source;
create table fleet_bag.stock(city text,sku text,name text,qty numeric,fractional boolean,version bigint default 0,incoming numeric default 0,target numeric,primary key(city,sku));
create table fleet_bag.usage_log(city text,sku text,ticket text,qty numeric);
create table fleet_bag.adjustments(request uuid,operator text,city text,sku text,action text,before_qty numeric,balance numeric,before_incoming numeric,incoming numeric,before_target numeric,target numeric,ref text);
insert into fleet_bag.stock values('C1','AA','Part',12,false,0,0,14);`)
await db.exec(sql.slice(sql.indexOf('create function fleet_source.matrix'),sql.indexOf('-- The HTTP'))+sql.slice(sql.indexOf('create table fleet_source.baseline'),sql.indexOf('create function fleet_source.pull')))
const cols=['Part Code','Description','List',...Array.from({length:14},(_,i)=>'C'+(i+1))].map(label=>({label}))
const mat=n=>({cols,rows:[{c:['AA','Part','Yes',n,...Array(13).fill(0)].map(v=>({v}))}]})
const logs=n=>({cols:['','','Part Code','','Qty Used','','Job Card / Ticket No.'].map(label=>({label})),rows:[['C1','','AA','',1,'','old'],['C1','','AA','',n,'','T']].map(vals=>({c:vals.map(v=>({v}))}))})
await db.exec("insert into fleet_bag.stock select 'C'||i,'AA','Part',0,false,0,0,0 from generate_series(2,14)i;insert into fleet_source.baseline select city,sku,qty,0,0 from fleet_bag.stock on conflict do nothing;")
async function sync(n,used){
 await db.query('select fleet_source.apply_snapshot($1,$2,$3)',[mat(n),mat(0),logs(used)].map(v=>JSON.stringify(v)))
 return Number((await db.query("select qty from fleet_bag.stock where city='C1'")).rows[0].qty)
}
assert.equal(await sync(12,0),12)
await db.exec("insert into fleet_bag.usage_log values('C1','AA','T',2);update fleet_bag.stock set qty=10 where city='C1'")
assert.equal(await sync(12,0),10)
assert.equal(await sync(10,2),10)
assert.equal(await sync(10,2),10)
assert.equal(await sync(14,2),14)
assert.equal(await sync(11,5),11)
await assert.rejects(sync(null,0))
assert.equal(await sync(11,5),11)
console.log('PASS: consumption, matching, replay, receipt, additional use and rejected partial import')
await db.close()
