import {activeTime} from './activeTime';
import React,{useEffect,useState} from 'react';
import {supabase} from '../../../lib/supabase';
import {normEid} from './monitorUtils';

export type Row={active_seconds:number|null;employee_id:string;seen_at:string};
// Share only across tracking screens in this running app. Never persist the key.
let rosterKey='';
type Person={employeeId:string;name:string};
export function DispatcherRoster({people,select,onRows}:{onRows:(rows:Row[])=>void;people:Person[];select:(id:string)=>void}){
 const [key,setKey]=useState(rosterKey);
 const [rows,setRows]=useState<Row[]>([]);
 useEffect(()=>{onRows(rows);},[rows,onRows]);
 const [notice,setNotice]=useState('');
 const [checked,setChecked]=useState('');
 async function unlock(file:File){
  try{
   if(file.size>500000)throw Error();
   // Read only the roster credential. Never render or execute imported HTML.
   const match=(await file.text()).match(/\bp_key\s*:\s*['"]([0-9a-f]{64})['"]/);
   if(!match)throw Error();
   setNotice('Connecting…');rosterKey=match[1];setKey(match[1]);
  }catch{setNotice('Choose FleetOps-Dispatcher-1.0.5.html, the private dispatcher copy.');}
 }
 useEffect(()=>{
  if(!key)return;
  const client=supabase;
  if(!client){setNotice('Database not configured.');rosterKey='';setKey('');return;}
  let stopped=false,timer:number;
  const poll=async()=>{
   const abort=new AbortController();
   const timeout=window.setTimeout(()=>abort.abort(),20000);
   try{
    let {data,error}=await client.rpc('fleet_timed_roster',{p_key:key}).abortSignal(abort.signal);
    if(error && error.code!=='42501') ({data,error}=await client.rpc('fleet_dispatch_roster',{p_key:key}).abortSignal(abort.signal));
    if(stopped)return;
    if(error?.code==='42501'){
     rosterKey='';setKey('');setRows([]);setChecked('');setNotice('Access denied. Select a valid dispatcher file.');return;
    }
    if(error||!Array.isArray(data))throw Error();
    setRows(data);setNotice('');setChecked(new Date().toLocaleTimeString());
   }catch{
    if(!stopped){setRows([]);setChecked('');setNotice('Roster unavailable. Retrying automatically.');}
   }finally{clearTimeout(timeout);}
   if(!stopped)timer=window.setTimeout(poll,5000);
  };
  void poll();
  return ()=>{stopped=true;clearTimeout(timer);};
 },[key]);
 return <section className="rounded-xl border border-slate-200 bg-white p-4 space-y-3">
  <div className="flex items-center justify-between gap-3">
   <h2 className="font-semibold">Active technicians {checked && '· '+rows.length}</h2>
   {key && <button className="text-sm underline" onClick={()=>{rosterKey='';setKey('');setRows([]);setChecked('');setNotice('');}}>Lock roster</button>}
  </div>
  {!key && <>
   <p className="text-sm text-slate-600">Select FleetOps-Dispatcher-1.0.5.html to unlock Android and web check-ins. The file stays on this device. Unlock once for both tracking tabs. Lock the roster or refresh to clear access.</p>
   <input type="file" accept=".html" className="w-full text-sm" aria-label="Choose dispatcher file" onChange={e=>{const f=e.target.files?.[0];e.target.value='';if(f)void unlock(f);}}/>
  </>}
  {notice && <p role="status" className="text-sm text-amber-800">{notice}</p>}
  {checked && <p className="text-xs text-slate-500">Phone updates in the last 5 minutes · Checked {checked} · Refreshes every 5 seconds. Active time (HH:MM:SS) runs from first to last check-in. A gap of 5 minutes resets it.</p>}
  {checked && !rows.length && <p className="text-sm">No recent check-ins. New shifts will appear automatically.</p>}
  {rows.map(row=>{
   const id=normEid(row.employee_id),person=people.find(t=>normEid(t.employeeId)===id);
   return <div key={id} className="flex flex-wrap items-center justify-between gap-2 border-t pt-2 text-sm">
    {person?<button className="text-blue-700 font-medium underline" onClick={()=>select(id)}>{person.name} · {id}</button>:<strong>{id}</strong>}
    <span className="text-xs">{Math.round((Date.now()-Date.parse(row.seen_at))/1000)>45?'Delayed':'Live'} · Phone check-in</span>
    <span className="font-medium tabular-nums">Active time {activeTime(row.active_seconds)}</span><span>Last update {new Date(row.seen_at).toLocaleTimeString()}</span>
   </div>;
  })}
 </section>;
}

