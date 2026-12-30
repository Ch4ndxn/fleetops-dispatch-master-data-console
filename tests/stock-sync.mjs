import vm from 'node:vm'
import {readFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const header=Array(16).fill('')
header[0]='Date Used';header[5]='Qty Used';header[14]='Remarks'
const rows=[header,Array(16).fill('')]
const stock=[['Part Code','','','Pune'],['A','Tube','',4]]
const sheet=matrix=>({
 getMaxRows:()=>6,getLastRow:()=>6,
 getRange:(start,col,length,width)=>({
  getValues:()=>matrix.slice(start-5,start-5+length).map(r=>r.slice(0,width)),
  getFormulas:()=>[Array.from({length:16},(_,i)=>i===3?'=formula':'')],
  setValues:([values])=>{assert.equal(values[3],'=formula');values[3]='A';matrix[start-5]=values;stock[1][3]-=values[5]}
 })
})
const logs=[{request:'uuid',ticket:'T12',sku:'A',qty:1,city:'Pune',vehicle:'EV',used_at:new Date().toISOString(),warranty:'Yes',employee:'T'}]
let last
const context={
 LockService:{getScriptLock:()=>({tryLock:()=>true,releaseLock:()=>{}})},
 SpreadsheetApp:{openById:()=>({getSheetByName:n=>sheet(n==='Consumption_Log'?rows:stock)}),flush:()=>{}},
 UrlFetchApp:{fetch:(_,opts)=>{
   const {balances}=JSON.parse(opts.payload).p
   if(balances)last=balances
   return {getResponseCode:()=>200,getContentText:()=>JSON.stringify({saved:true,versions:[['Pune','A',1]],logs})}
 }}
}
vm.runInNewContext(readFileSync('integrations/FleetStock.gs','utf8'),context)
context.syncFleetStock()
context.syncFleetStock()
assert.deepEqual(last,[['Pune','A',3,1]])
rows[1][14]='Manual'
assert.throws(()=>context.syncFleetStock(),/duplicate/)
console.log('PASS: formula preservation, repeat sync and manual duplicate detection')
