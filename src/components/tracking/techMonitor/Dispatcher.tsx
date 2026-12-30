import React,{useState,useEffect} from 'react';
import {createClient} from '@supabase/supabase-js';
import type {Reading} from './ShiftPanel';
import {warnings} from './shiftStats';
import {normEid} from './monitorUtils';

const url=import.meta.env.VITE_SUPABASE_URL, key=import.meta.env.VITE_SUPABASE_ANON_KEY;
// Keep dispatcher credentials in memory and separate from the public console client.
const manager=url && key ? createClient(url,key,{auth:{persistSession:false,detectSessionInUrl:false,storageKey:'fleet-monitor'}}):null;
export function useDispatch(selected:string|null,select:(id:string)=>void){
  const [signed,setSigned]=useState(false);
  const [rows,setRows]=useState<Reading[]>([]);
  const [error,setError]=useState('');
  const [busy,setBusy]=useState(false);
  useEffect(()=>{
    if(!manager)return;
    const {data}=manager.auth.onAuthStateChange((_,session)=>{
      setSigned(!!session);if(!session)setRows([]);
    });
    return ()=>data.subscription.unsubscribe();
  },[]);
  useEffect(()=>{
    const client=manager;
    if(!client || !signed)return;
    let cancelled=false,timer=0;
    async function poll(){
      try{
        const res=await client!.rpc('fleet_monitor_read',{p_employee:null});
        if(res.error || !Array.isArray(res.data))throw Error();
        const list:Reading[]=res.data;
        const chosen=list.find(r=>normEid(r.employee_id)===selected);
        if(chosen){
          const detail=await client!.rpc('fleet_monitor_read',{p_employee:chosen.employee_id});
          if(detail.error)throw Error();
          if(detail.data?.[0]?.started===chosen.started)chosen.trail=detail.data[0].trail;
        }
        if(!cancelled){setRows(list);setError('');}
      }catch{
        if(!cancelled){setRows([]);setError('Unable to load shifts. Check dispatcher access, database setup and connectivity.');}
      }finally{if(!cancelled)timer=window.setTimeout(poll,15000);}
    }
    void poll();
    return ()=>{cancelled=true;window.clearTimeout(timer);};
  },[signed,selected]);
  const panel=<section className="rounded-xl bg-slate-900 text-white p-4 space-y-3 text-sm">
    <div className="flex justify-between"><strong>Dispatcher · Active shifts</strong>
    {signed && <button onClick={()=>{setRows([]);setSigned(false);setError('');void manager?.auth.signOut({scope:'local'});}}>Sign out</button>}</div>
    {!signed ? <form className="flex flex-wrap gap-2" onSubmit={async e=>{
      e.preventDefault();
      const form=e.currentTarget, data=new FormData(form);
      form.reset();setBusy(true);setError('');
      try{
        const result=await manager?.auth.signInWithPassword({email:String(data.get('email')),password:String(data.get('password'))});
        if(!result || result.error)throw Error();
      }catch{setError('Dispatcher sign-in failed. Check your account and connection.');}
      finally{setBusy(false);}
    }}>
      <input required name="email" type="email" aria-label="Dispatcher email" placeholder="Dispatcher email" className="rounded p-2 text-slate-900"/>
      <input required name="password" type="password" aria-label="Dispatcher password" placeholder="Password" className="rounded p-2 text-slate-900"/>
      <button disabled={busy||!manager} className="rounded bg-teal-700 px-4 py-2">Sign in for automatic updates</button>
    </form> : <>
      {!error && <p>{rows.length} reporting in the past 5 minutes · refreshes every 15 seconds</p>}
      {rows.map(r=><button className="block rounded bg-slate-800 p-2 w-full text-left" key={r.employee_id} onClick={()=>select(normEid(r.employee_id))}>
        {r.employee_id} · {r.battery??'—'}% · {new Date(r.seen_at).toLocaleTimeString()} <span className="text-amber-300">{warnings(r).join(' · ')}</span>
      </button>)}
    </>}
    {error && <p role="alert" className="text-amber-200">{error}</p>}
  </section>;
  return {rows:signed?rows:[],panel};
}
