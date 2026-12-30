import React,{useState,useEffect} from 'react';
import {supabase} from '../../../lib/supabase';
import type {Reading} from './ShiftPanel';

// Memory only, shared by the three tracking views until lock or reload.
let currentKey='';
export function useHistoryAccess(){
 const [key,setKey]=useState(currentKey);
 const [notice,setNotice]=useState('');
 const [allowed,setAllowed]=useState(false);
 const [saved,setSaved]=useState<Reading[]>([]);
 function lock(message=''){
  currentKey='';setKey('');setSaved([]);setAllowed(false);setNotice(message);
 }
 async function unlock(file:File){
  try{
   if(file.size>2048)throw Error();
   const value=JSON.parse(await file.text())?.fleetops_history_key;
   if(typeof value!=='string'||!/^[a-f0-9]{64}$/.test(value))throw Error();
   setNotice('Checking access…');setKey(value);
  }catch{lock('Select FleetOps-History-Access.json. The roster HTML file only opens the roster.');}
 }
 useEffect(()=>{
  const db=supabase;
  if(!key)return;
  if(!db){lock('Database unavailable.');return;}
  let stopped=false,timer:number;
  const load=async()=>{
   const abort=new AbortController();
   const timeout=window.setTimeout(()=>abort.abort(),20000);
   try{
    const {data,error}=await db.rpc('fleet_history_key_read',{p_key:key,p_employee:null}).abortSignal(abort.signal);
    if(stopped)return;
    if(error?.code==='42501'){lock('Access denied. Choose a valid private history file.');return;}
    if(error||!Array.isArray(data))throw Error();
    currentKey=key;setAllowed(true);setSaved(data);setNotice('');
   }catch{
    if(!stopped){setSaved([]);setAllowed(false);setNotice('Could not refresh history. Retrying…');}
   }finally{clearTimeout(timeout);}
   if(!stopped)timer=window.setTimeout(load,5000);
  };
  void load();
  return ()=>{stopped=true;clearTimeout(timer);};
 },[key]);
 const access=<section className="rounded-xl border border-slate-200 bg-white p-4 space-y-2">
  <div className="flex flex-wrap justify-between gap-2"><h2 className="font-semibold">24-hour history</h2>
   {key && <button className="text-sm underline" onClick={()=>lock()}>Lock history</button>}
  </div>
  <p className="text-sm text-slate-600">Only shifts with Optional 24-hour history enabled in Android 1.0.8 or later appear here. Each reading expires after 24 hours.</p>
  {!key && <>
   <p className="text-sm">Choose FleetOps-History-Access.json to view saved GPS, battery and routes. Keep this file private. Unlock once for Live, Technician and Session Tracking. Lock or refresh to clear access.</p>
   <input type="file" accept=".json" className="w-full text-sm" aria-label="Choose private history file" onChange={e=>{const f=e.target.files?.[0];e.target.value='';if(f)void unlock(f);}}/>
  </>}
  {notice && <p role="status" className="text-sm text-amber-800">{notice}</p>}
  {allowed && <p className="text-sm text-emerald-800">History unlocked · {saved.length} technicians with saved updates</p>}
  {allowed && saved.map(row=>{
   const gps=Number.isFinite(row.lat)&&Number.isFinite(row.lng)&&row.fix_at;
   const stamp=(v:string)=>new Date(v).toLocaleString('en-IN',{dateStyle:'short',timeStyle:'medium'});
   return <div key={row.employee_id} className="flex items-center flex-wrap justify-between gap-3 text-sm border-t pt-3">
    <strong>{row.employee_id}</strong>
    <span>{row.battery==null?'Battery unavailable':row.battery+'%'+(row.charging?' · Charging':'')+' · '+stamp(row.battery_at||row.seen_at)}</span>
    {gps?<a href={'https://www.google.com/maps/search/?api=1&query='+row.lat+','+row.lng} target="_blank" rel="noopener noreferrer" className="text-blue-700 underline">GPS · {stamp(gps)} ↗</a>:<span>Waiting for GPS</span>}
   </div>;
  })}
 </section>;
 return {access,allowed,saved,historyKey:allowed?key:''};
}
