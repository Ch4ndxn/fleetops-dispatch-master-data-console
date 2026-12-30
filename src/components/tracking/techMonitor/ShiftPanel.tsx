import {useHistoryAccess} from './HistoryAccess';
import {activeTime} from './activeTime';
import React, {useEffect, useState} from 'react';
import {supabase} from '../../../lib/supabase';
import type {LatestLocation} from './useLatestLocations';
import {normEid} from './monitorUtils';

export type Reading = {
  saved?:boolean; battery_at?:string|null; active_seconds?:number|null; employee_id:string; battery:number|null; charging:boolean|null;
  lat:number|null; lng:number|null; accuracy:number|null; fix_at:string|null; seen_at:string;
};

export function batteryText(row?: Reading) {
  if (row?.battery == null) return 'Battery unavailable';
  return (row.saved?'Last saved · ':'') + row.battery + '%' + (row.charging ? ' · Charging' : row.charging === false ? ' · On battery' : '');
}

export function useShifts(base:Map<string,LatestLocation>) {
  const {access,allowed,saved,historyKey}=useHistoryAccess();
  const cacheKey='fleetops.selectedShifts.v1';
  const [codes,setCodes]=useState<string[]>(()=>{
    try {
      const list:unknown=JSON.parse(sessionStorage.getItem(cacheKey) || '[]');
      return Array.isArray(list)?list.filter(c=>typeof c==='string' && /^[a-f0-9]{32}$/.test(c)):[];
    } catch {return [];}
  });
  const [remember,setRemember]=useState(codes.length>0);
  const [storageError,setStorageError]=useState(false);
  useEffect(()=>{
    try{
      if(remember && codes.length)sessionStorage.setItem(cacheKey,JSON.stringify(codes));
      else sessionStorage.removeItem(cacheKey);
      setStorageError(false);
    }catch{setStorageError(true);}
  },[remember,codes]);
  const [rows,setRows]=useState<Record<string,Reading>>({});
  const [message,setMessage]=useState('');
  const [input,setInput]=useState('');
  useEffect(()=>{
    const client=supabase;
    if(!client || !codes.length) {setRows({});setMessage('');return;}
    let cancelled=false;
    let timer:number;
    const poll=async()=>{
      const next:Record<string,Reading>={};
      let offline=false;
      await Promise.all(codes.map(async code=>{
        try {
          let {data,error}=await client.rpc('fleet_timed_read',{p_view:code});
          // Older databases only have the original function the dispatcher file uses.
          if(error && error.code!=='42501') ({data,error}=await client.rpc('fleet_share_read',{p_view:code}));
          if(error) throw error;
          if(data?.[0]) next[code]=data[0];
        } catch { offline=true; }
      }));
      if(cancelled)return;
      setRows(next);
      setMessage(offline?'Cannot refresh private shifts. Retrying…':
        codes.length!==Object.keys(next).length?'A shift is waiting for an update, ended or expired.':'');
      timer=window.setTimeout(poll,5000);
    };
    void poll();
    return ()=>{cancelled=true;window.clearTimeout(timer);};
  },[codes]);
  const [open,setOpen]=useState<Reading[]>([]);
  useEffect(()=>{
    const client=supabase; if(!client)return;
    let stop=false,timer:number;
    const poll=async()=>{
      try{
        const {data,error}=await client.rpc('fleet_open_latest');
        if(!stop)setOpen(!error&&Array.isArray(data)?data:[]);
      }catch{if(!stop)setOpen([]);}
      if(!stop)timer=window.setTimeout(poll,5000);
    };
    void poll();
    return ()=>{stop=true;window.clearTimeout(timer);};
  },[]);
  const readings=new Map<string,Reading>();
  const locations=new Map(base);
  const addLocation=(row:Reading)=>{
    const key=normEid(row.employee_id);
    if(row.lat==null||row.lng==null||!row.fix_at)return;
    const previous=locations.get(key);
    if(previous && Date.parse(previous.updated_at)>=Date.parse(row.fix_at))return;
    locations.set(key,{employee_id:key,tech_name:key,lat:row.lat,lng:row.lng,accuracy:row.accuracy,updated_at:row.fix_at});
  };
  for(const [code,row] of Object.entries(rows)){
    if(!codes.includes(code) || Date.now()-Date.parse(row.seen_at)>300000) continue;
    const key=normEid(row.employee_id);
    const old=readings.get(key);
    if(old && Date.parse(old.seen_at)>Date.parse(row.seen_at))continue;
    readings.set(key,row);
    addLocation(row);
  }
  for(const row of open){
    const key=normEid(row.employee_id);
    const old=readings.get(key);
    if(!old||Date.parse(row.seen_at)>Date.parse(old.seen_at))readings.set(key,{...row,active_seconds:old?.active_seconds});
    addLocation(row);
  }
  const selectedCount=readings.size;
  if(allowed)for(const row of saved){
    const key=normEid(row.employee_id);
    const live=readings.get(key);
    if(!live||Date.parse(row.seen_at)>Date.parse(live.seen_at)){
      readings.set(key,{...row,saved:true,active_seconds:live?.active_seconds});
    }
    addLocation(row);
  }
  const panel=<>{access}<section className="rounded-xl border border-slate-200 p-4 bg-white space-y-2">
    <h2 className="font-semibold">Private shift readings</h2>
    <p className="text-sm">{codes.length ? selectedCount+' active in your selection · '+codes.length+' codes selected' : 'No private readings selected. Use Send code in the technician app to add a shift. The Live filter measures GPS freshness.'}</p>
    <form className="flex flex-wrap gap-2" onSubmit={e=>{
      e.preventDefault();
      const code=input.match(/\b[a-f0-9]{32}\b/i)?.[0].toLowerCase();
      if(!code || !supabase) {setMessage(!code?'Paste the 32-character shift code.':'Supabase is not configured.');return;}
      setInput('');setMessage('Checking shift…');setCodes(old=>[...old.filter(c=>c!==code),code]);
    }}>
      <input className="border rounded-lg p-2 text-sm grow" type="password" value={input} autoComplete="off"
        placeholder="Paste shift code or message" aria-label="Shift code" onChange={e=>setInput(e.target.value)}/>
      <button className="bg-slate-900 text-white rounded-lg px-4 py-2 text-sm">View shift</button>
    </form>
    {message && <p className="text-xs text-amber-800">{message}</p>}
    {codes.map((code,i)=>{
      const row=rows[code];
      return <div className="flex flex-wrap gap-3 items-center text-sm" key={code}>
        <span className="grow">{row ? row.employee_id+' · Active time '+activeTime(row.active_seconds)+' · '+batteryText(row)+' · '+new Date(row.seen_at).toLocaleTimeString() + (row.fix_at ? ' · GPS ' + Math.max(0, Math.floor((Date.now()-Date.parse(row.fix_at))/1000)) + 's ago' : ' · Waiting for GPS') : 'Shift '+(i+1)+' · No current reading'}</span>
        {row?.fix_at && row.lat!=null && row.lng!=null && <a target="_blank" rel="noopener noreferrer" className="text-blue-700 underline" href={'https://www.google.com/maps/search/?api=1&query='+row.lat+','+row.lng}>{Date.now()-Date.parse(row.fix_at)>45000?'Last known GPS':'Open GPS fix'}</a>}
        <button className="underline" onClick={()=>setCodes(c=>c.filter(x=>x!==code))}>Remove</button>
      </div>;
    })}
    <label className="text-xs text-slate-600"><input type="checkbox" checked={remember} onChange={e=>setRemember(e.target.checked)} /> Keep codes through refreshes in this tab. Leave off on shared computers.</label>
    {storageError && remember && <p>Tab storage unavailable. Re-enter codes after refreshing.</p>}
  </section></>;
  return {locations,readings,panel,allowed,historyKey};
}

