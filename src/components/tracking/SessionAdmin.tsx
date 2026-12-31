import React,{useEffect,useRef,useState} from 'react';
import {LockKeyhole,RefreshCw,ShieldCheck,Smartphone} from 'lucide-react';
import {supabase} from '../../lib/supabase';

type Phone={employee:string;name:string|null;ref:string;seen:string;fix:string|null;battery:number|null;charging:boolean|null;pinned:boolean;fresh:boolean;sessions:number};
type Action='primary'|'auto'|'terminate';
const titles={primary:'Set primary',auto:'Use automatic selection',terminate:'Terminate session'};
const stamp=(v:string|null)=>v?new Date(v).toLocaleString('en-IN',{timeZone:'Asia/Kolkata',dateStyle:'medium',timeStyle:'medium'}):'No fix';

export default function SessionAdmin(){
 const secret=useRef(''),epoch=useRef(0),busy=useRef(false);
 const [rows,setRows]=useState<Phone[]|null>(null);
 const [message,note]=useState(''),[waiting,setWaiting]=useState(false);
 const [search,setSearch]=useState(''),[only,setOnly]=useState(false);
 const [confirm,ask]=useState<{phone:Phone;action:Action}|null>(null);
 function lock(){
   epoch.current++;secret.current='';busy.current=false;setWaiting(false);setRows(null);setSearch('');setOnly(false);ask(null);note('');
 }
 useEffect(()=>{
   if(rows===null)return;
   const id=window.setTimeout(lock,300000);
   const hide=()=>{if(document.hidden)lock()};
   document.addEventListener('visibilitychange',hide);
   return ()=>{clearTimeout(id);document.removeEventListener('visibilitychange',hide)};
 },[rows]);
 useEffect(()=>()=>{secret.current='';epoch.current++},[]);
 async function request(action:Action|'list'='list',phone?:Phone){
   if(busy.current)return;
   const token=epoch.current;
   busy.current=true;setWaiting(true);note('');
   try{
     if(!supabase)throw Error();
     const {data,error}=await supabase.rpc('fleet_session_admin',{p_code:secret.current,p_action:action,p_employee:phone?.employee??null,p_ref:phone?.ref??null}).abortSignal(AbortSignal.timeout(15000));
     if(token!==epoch.current)return;
     if(error||!Array.isArray(data)){
       if(error?.code==='42501'){lock();note('Invalid admin code.');return}
       if(rows===null)secret.current='';
       ask(null);note(error?.code==='P0001'?error.message:'Could not verify the session list. Refresh before trying again.');return;
     }
     setRows(data as Phone[]);ask(null);
     if(action!=='list')note((action==='terminate'?'Tracking ended':action==='primary'?'Primary selected':'Automatic selection restored')+' · '+phone?.employee+' · '+phone?.ref.slice(0,10));
   }catch{if(token===epoch.current){if(rows===null)secret.current='';ask(null);note('Connection failed. Check the session list before retrying.');}}
   finally{if(token===epoch.current){busy.current=false;setWaiting(false)}}
 }
 const duplicateCount=new Set(rows?.filter(r=>r.sessions>1).map(r=>r.employee)).size;
 const filtered=rows?.filter(r=>(!only||r.sessions>1)&&[r.employee,r.name,r.ref.slice(0,10)].join(' ').toLowerCase().includes(search.trim().toLowerCase()));
 const button='rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium disabled:opacity-40';
 return <div className="max-w-5xl mx-auto space-y-4 text-slate-900">
   <header className="flex flex-wrap items-center gap-3">
    <ShieldCheck className="text-blue-700"/><h1 className="text-xl font-semibold grow">Session Admin</h1>
    {rows&&<><button className={button} disabled={waiting} onClick={()=>void request()}><RefreshCw className="inline w-4 h-4"/> Refresh</button><button className={button} onClick={lock}>Lock</button></>}
   </header>
   {message&&<p role="status" className="bg-blue-50 rounded-lg p-3 text-sm">{message}</p>}
   {!rows?<form className="mx-auto max-w-md rounded-2xl border bg-white p-6 space-y-4" onSubmit={e=>{
     e.preventDefault();const field=e.currentTarget.elements.namedItem('code') as HTMLInputElement;
     secret.current=field.value.trim();field.value='';void request();
   }}>
    <LockKeyhole className="text-blue-700"/><h2 className="font-semibold">Manage technician phones</h2>
    <p className="text-sm text-slate-600">Choose the reporting session or stop an old one. The panel locks when hidden or after five minutes without a refresh.</p>
    <label className="block text-sm font-medium">Private admin code<input autoComplete="off" name="code" required type="password" className="block mt-2 rounded-lg border p-3 w-full" disabled={waiting}/></label>
    <button className="w-full rounded-lg bg-blue-700 text-white p-3" disabled={waiting}>{waiting?'Checking…':'Unlock sessions'}</button>
   </form>:<>
    <div className="rounded-xl bg-slate-900 p-5 text-white">
      <div className="font-semibold">{rows.length} open sessions · {duplicateCount} technicians with multiple sessions</div>
      <p className="mt-2 text-sm text-slate-300">Primary controls the Android feed until it ends or you switch back to automatic. Automatic uses the latest GPS fix. Multiple sessions may include an old shift on the same phone. All times are IST.</p>
    </div>
    <div className="flex flex-wrap gap-4 items-center">
      <input className="rounded-lg border bg-white p-2 grow" placeholder="Search technician, ID or session" aria-label="Search sessions" value={search} onChange={e=>setSearch(e.target.value)}/>
      <label className="text-sm"><input type="checkbox" checked={only} onChange={e=>setOnly(e.target.checked)}/> Multiple sessions only</label>
    </div>
    {!filtered?.length&&<p className="p-6 text-center">No matching open sessions.</p>}
    {filtered?.map(r=><article key={r.ref} className="rounded-xl border p-4 bg-white space-y-3">
      <div className="flex items-center flex-wrap gap-2"><Smartphone size={18}/><strong>{r.name||r.employee}</strong>
        <span className="text-sm text-slate-600">{r.employee}</span>
        <code className="rounded bg-slate-100 p-1">{r.ref.slice(0,10)}</code>
        {r.pinned&&<strong className="text-emerald-700">Primary</strong>}
        {r.sessions>1&&<span className="text-amber-800">{r.sessions} sessions</span>}
      </div>
      <div className="flex flex-wrap gap-4 text-sm text-slate-600">
        <span>{r.fresh?'Recent':'Stale'} · {stamp(r.seen)}</span><span>GPS · {stamp(r.fix)}</span>
        <span>{r.battery==null?'Battery unavailable':r.battery+'%'} {r.charging?'· Charging':''}</span>
      </div>
      <div className="flex flex-wrap gap-3">
       <button className={button} disabled={waiting||(!r.pinned&&!r.fresh)} onClick={()=>ask({action:r.pinned?'auto':'primary',phone:r})}>{r.pinned?titles.auto:titles.primary}</button>
       <button className={button+' text-red-700'} disabled={waiting} onClick={()=>ask({action:'terminate',phone:r})}>Terminate session</button>
      </div>
      {confirm?.phone.ref===r.ref&&<div role="alert" className="bg-slate-50 p-4 rounded-lg text-sm space-y-3">
        <strong>{titles[confirm.action]} · {r.employee} · {r.ref.slice(0,10)}?</strong>
        <p>{confirm.action==='terminate'?'This blocks further GPS and battery reports from this shift. A new shift can reconnect. The phone stays signed in.':confirm.action==='primary'?'Only this session will supply new Android tracking and activity readings. Other sessions stay open.':'The most recent GPS fix will be used again.'}</p>
        <button disabled={waiting} className="bg-slate-900 text-white rounded-lg px-4 py-2 mr-2" onClick={()=>void request(confirm.action,r)}>Confirm</button>
        <button disabled={waiting} className={button} onClick={()=>ask(null)}>Cancel</button>
      </div>}
    </article>)}
   </>}
 </div>
}
