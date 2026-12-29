import React,{useEffect,useRef,useState} from 'react';
import {supabase} from '../../lib/supabase';

type Fix={lat:number;lng:number;accuracy:number;ts:Date};
type Battery={level:number;charging:boolean};
const randomKey=()=>Array.from(crypto.getRandomValues(new Uint8Array(16)),b=>b.toString(16).padStart(2,'0')).join('');

export function PrivatePhoneShare({employeeId,fix}:{employeeId:string;fix:Fix}) {
  const [keys,setKeys]=useState<{view:string;write:string}|null>(()=>({view:randomKey(),write:randomKey()}));
  const [note,setNote]=useState('Connecting…');
  const last=useRef(fix);
  useEffect(()=>{last.current=fix;},[fix]);
  useEffect(()=>{
    const client=supabase;
    if(!keys || !client)return;
    const params={p_view:keys.view,p_write:keys.write,p_employee:employeeId.trim()};
    let stopped=false,started=false;
    let timer:number;
    const send=async()=>{
      let battery:Battery|undefined;
      try {battery=await (navigator as Navigator & {getBattery?:()=>Promise<Battery>}).getBattery?.();} catch { /* browser does not expose battery */ }
      if(stopped)return;
      started=true;
      const f=last.current;
      const percent=battery && Number.isFinite(battery.level)?Math.round(100*battery.level):null;
      try {
        const {error,data}=await client.rpc('fleet_share_write',{...params,p_lat:f.lat,p_lng:f.lng,p_accuracy:f.accuracy,
          p_fix_ms:f.ts.getTime(),p_battery:percent,p_charging:battery?.charging??null});
        if(error || !data)throw new Error();
        if(!stopped)setNote(percent==null?'Phone battery unavailable in this browser. Use the Android app.':percent+'% · '+(battery?.charging?'Charging':'On battery'));
      } catch {if(!stopped)setNote('Update failed. Retrying…');}
      if(!stopped)timer=window.setTimeout(send,5000);
    };
    timer=window.setTimeout(send,0);
    return ()=>{stopped=true;window.clearTimeout(timer);if(started)void client.rpc('fleet_share_write',{...params,p_end:true}).then(()=>{});};
  },[employeeId,keys]);
  return <section className="mt-3 text-xs space-y-2">
    <p>Anyone with this code can see your latest GPS and phone status. Stopping private sharing leaves standard GPS tracking on.</p>
    {keys ? <>
      <p>{note}</p>
      <div className="select-all break-all font-mono">{keys.view}</div>
      <button onClick={()=>void navigator.clipboard.writeText(keys.view).catch(()=>setNote('Select and copy the code above.'))} className="underline mr-4">Copy private code</button>
      <button onClick={()=>setKeys(null)} className="underline">Stop private sharing</button>
    </>:<button className="rounded-lg p-2 bg-sky-800" onClick={()=>{setNote('Connecting…');setKeys({view:randomKey(),write:randomKey()});}}>Resume private sharing</button>}
  </section>;
}
