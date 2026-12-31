import OperationsView from './OperationsView';
import SessionReports from './SessionReports';
import React,{useEffect,useRef,useState} from 'react';
import {LockKeyhole,RefreshCw,ShieldCheck,Smartphone} from 'lucide-react';
import {supabase} from '../../lib/supabase';

type Phone={employee:string;name:string|null;ref:string;seen:string;fix:string|null;battery:number|null;charging:boolean|null;pinned:boolean;fresh:boolean;sessions:number};
type Action='primary'|'auto'|'terminate';
const titles={primary:'Set primary',auto:'Use automatic selection',terminate:'Terminate session'};
const stamp=(v:string|null)=>v?new Date(v).toLocaleString('en-IN',{timeZone:'Asia/Kolkata',dateStyle:'medium',timeStyle:'medium'}):'No fix';

const age=(v:string,now:number)=>{
 const seconds=Math.max(0,Math.floor((now-Date.parse(v))/1000));
 return seconds<60?seconds+'s ago':seconds<3600?Math.floor(seconds/60)+'m ago':seconds<86400?Math.floor(seconds/3600)+'h ago':Math.floor(seconds/86400)+'d ago';
};
const low=(r:Phone)=>r.battery!=null&&r.battery<=20&&!r.charging;
const gpsDelayed=(r:Phone,now:number)=>r.fresh&&(!r.fix||Date.parse(r.fix)<now-300000);
const filters=['All open','Active','Stale','Conflicts','GPS delayed','Low battery'] as const;
type Filter=typeof filters[number];

export default function SessionAdmin(){
 const secret=useRef(''),epoch=useRef(0),busy=useRef(false);
 const [rows,setRows]=useState<Phone[]|null>(null);
 const [message,note]=useState(''),[waiting,setWaiting]=useState(false);
 const [search,setSearch]=useState(''),[only,setOnly]=useState(false);
 const [confirm,ask]=useState<{phone:Phone;action:Action}|null>(null);
 const [filter,select]=useState<Filter>('All open');
 const [updated,stampList]=useState(0),[manual,renew]=useState(0);
 const [poll,autoRefresh]=useState(true),[failed,fail]=useState(false);
 const unlocked=rows!==null;
 function lock(){
   select('All open');stampList(0);autoRefresh(true);fail(false);
   epoch.current++;secret.current='';busy.current=false;setWaiting(false);setRows(null);setSearch('');setOnly(false);ask(null);note('');
 }
 useEffect(()=>{
   if(!unlocked)return;
   const id=window.setTimeout(lock,300000);
   const hide=()=>{if(document.hidden)lock()};
   document.addEventListener('visibilitychange',hide);
   return ()=>{clearTimeout(id);document.removeEventListener('visibilitychange',hide)};
 },[unlocked,manual]);
 useEffect(()=>{
   if(!unlocked||!poll||confirm)return;
   const id=window.setInterval(()=>{if(!document.hidden)void request('list',undefined,true)},30000);
   return ()=>clearInterval(id);
 },[unlocked,poll,confirm]);
 useEffect(()=>()=>{secret.current='';epoch.current++},[]);
 async function request(action:Action|'list'='list',phone?:Phone,background=false){
   if(busy.current)return;
   const token=epoch.current;
   busy.current=true;setWaiting(true);if(!background)note('');
   try{
     if(!supabase)throw Error();
     const {data,error}=await supabase.rpc('fleet_session_admin',{p_code:secret.current,p_action:action,p_employee:phone?.employee??null,p_ref:phone?.ref??null}).abortSignal(AbortSignal.timeout(15000));
     if(token!==epoch.current)return;
     if(document.hidden){lock();return}
     if(error||!Array.isArray(data)){
       if(error?.code==='42501'){lock();note('Invalid admin code.');return}
       if(rows===null)secret.current='';else fail(true);
       ask(null);note(error?.code==='P0001'?error.message:'Could not verify the session list. Refresh before trying again.');return;
     }
     const now=Date.now();
     if(!background)renew(now);
     if(background)note(prev=>prev.startsWith('Connection failed')||prev.startsWith('Could not verify')?'':prev);
     stampList(now);fail(false);setRows(data as Phone[]);ask(null);
     if(action!=='list')note((action==='terminate'?'Tracking ended':action==='primary'?'Primary selected':'Automatic selection restored')+' · '+phone?.employee+' · '+phone?.ref.slice(0,10));
   }catch{if(token===epoch.current){if(rows===null)secret.current='';else fail(true);ask(null);note('Connection failed. Check the session list before retrying.');}}
   finally{if(token===epoch.current){busy.current=false;setWaiting(false)}}
 }
 const phones=rows??[];
 const active=new Map<string,number>();
 for(const r of phones)if(r.fresh)active.set(r.employee,(active.get(r.employee)??0)+1);
 const conflict=(r:Phone)=>r.fresh&&(active.get(r.employee)??0)>1;
 const tests:Record<Filter,(r:Phone)=>boolean>={
   'All open':()=>true,Active:r=>r.fresh,Stale:r=>!r.fresh,Conflicts:conflict,
   'GPS delayed':r=>gpsDelayed(r,updated),'Low battery':r=>r.fresh&&low(r)
 };
 const filtered=phones.filter(r=>tests[filter](r)&&(!only||r.sessions>1)&&
   [r.employee,r.name,r.ref.slice(0,10)].join(' ').toLowerCase().includes(search.trim().toLowerCase()))
   .sort((a,b)=>Number(b.fresh)-Number(a.fresh)||Number(conflict(b))-Number(conflict(a))||Date.parse(b.seen)-Date.parse(a.seen));
 const conflicts=[...active.values()].filter(n=>n>1).length;
 const button='rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium disabled:opacity-40';
 return <div className="max-w-5xl mx-auto space-y-4 text-slate-900">
   <header className="flex flex-wrap items-center gap-3">
    <ShieldCheck className="text-blue-700"/><h1 className="text-xl font-semibold grow">Session Admin</h1>
    {rows&&<><button className={button} disabled={waiting} onClick={()=>void request()}><RefreshCw className="inline w-4 h-4"/> Refresh</button><button className={button} onClick={lock}>Lock</button></>}
   </header>
   <a className="inline-block text-blue-700 text-sm underline" href="#session-controls" onClick={e=>{e.preventDefault();document.getElementById("session-controls")?.scrollIntoView({block:"start"})}}>{unlocked?"Jump to session controls":"Jump to admin unlock"}</a>
   <OperationsView admin={unlocked}/>
   <div id="session-controls" className="scroll-mt-24"/>
   {message&&<p role="status" className="bg-blue-50 rounded-lg p-3 text-sm">{message}</p>}
   {!rows?<form className="mx-auto max-w-md rounded-2xl border bg-white p-6 space-y-4" onSubmit={e=>{
     e.preventDefault();const field=e.currentTarget.elements.namedItem('code') as HTMLInputElement;
     secret.current=field.value.trim();field.value='';void request();
   }}>
    <LockKeyhole className="text-blue-700"/><h2 className="font-semibold">Manage technician phones</h2>
    <p className="text-sm text-slate-600">Find active sessions, check GPS and battery alerts, and choose the primary phone. The panel locks when hidden or five minutes after unlocking, a manual refresh or a confirmed action.</p>
    <label className="block text-sm font-medium">Private admin code<input autoComplete="off" name="code" required type="password" className="block mt-2 rounded-lg border p-3 w-full" disabled={waiting}/></label>
    <button className="w-full rounded-lg bg-blue-700 text-white p-3" disabled={waiting}>{waiting?'Checking…':'Unlock sessions'}</button>
   </form>:<>
    <SessionReports secret={secret} updated={updated} lock={lock}/>
    <div className="rounded-xl bg-slate-900 p-4 text-white space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <strong>{active.size} active technician{active.size===1?'':'s'}</strong>
        <label className="text-sm"><input type="checkbox" checked={poll} onChange={e=>autoRefresh(e.target.checked)}/> Auto-refresh · 30s</label>
      </div>
      <p className="text-sm text-slate-300">Updated {stamp(new Date(updated).toISOString())} IST · Active means a report within 5 minutes of this update. GPS is checked separately.</p>
      {confirm&&<p className="text-sm text-amber-200">Updates paused while you confirm.</p>}
    </div>
    {failed&&<p role="alert" className="bg-amber-50 text-amber-900 p-3 rounded-lg">Showing the last successful update. Refresh before managing sessions.</p>}
    <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2" aria-label="Session filters">
      {filters.map(f=><button key={f} aria-pressed={filter===f} onClick={()=>{select(f);setOnly(false);setSearch('');ask(null)}}
        className={'text-left p-3 rounded-xl border '+(filter===f?'bg-blue-50 border-blue-600 ring-1 ring-blue-600':'bg-white border-slate-200 hover:border-blue-400')}>
        <span className="block text-xs font-semibold">{f}</span>
        <strong className={'text-2xl '+(f==='Active'?'text-emerald-700':f==='Conflicts'&&conflicts?'text-red-700':'')}>{phones.filter(tests[f]).length}</strong>
      </button>)}
    </div>
    {conflicts>0&&<div className="rounded-lg p-3 text-sm bg-red-50 text-red-900">
      <strong>{conflicts} technician{conflicts===1?' has':'s have'} multiple active sessions.</strong> Check the references before ending a shift. Sessions can come from the same phone.
    </div>}
    <p className="text-xs text-slate-600">Counts are sessions. GPS delayed means the fix is missing or over 5 minutes old. Low battery means 20% or less without charging. Both alerts apply to active sessions.</p>
    <div className="flex flex-wrap gap-4 items-center">
      <input className="rounded-lg border bg-white p-2 grow" placeholder="Search technician, ID or session" aria-label="Search sessions" value={search} onChange={e=>{ask(null);setSearch(e.target.value)}}/>
      <label className="text-sm"><input type="checkbox" checked={only} onChange={e=>{ask(null);setOnly(e.target.checked)}}/> Multiple sessions only</label>
    </div>
    <p className="text-sm font-medium">{filter} · {filtered.length} shown · Active first</p>
    {!filtered?.length&&<p className="p-6 text-center">No matching open sessions.</p>}
    <p className="text-xs text-slate-600">Primary supplies tracking until switched or ended. Automatic selection uses the latest GPS fix.</p>
    {filtered?.map(r=><article key={r.ref} className="rounded-xl border p-4 bg-white space-y-3">
      <div className="flex items-center flex-wrap gap-2"><span className={'rounded-full px-2 py-1 text-xs font-bold '+(r.fresh?'bg-emerald-100 text-emerald-800':'bg-slate-100 text-slate-600')}>{r.fresh?'Active':'Stale'}</span>
        <Smartphone size={18}/><strong>{r.name||r.employee}</strong>
        <span className="text-sm text-slate-600">{r.employee}</span>
        <code className="rounded bg-slate-100 p-1">{r.ref.slice(0,10)}</code>
        {r.pinned&&<strong className="text-emerald-700">Primary</strong>}
        {conflict(r)&&<strong className="text-red-700 text-sm">{active.get(r.employee)} active sessions</strong>}
        {r.pinned&&!r.fresh&&<strong className="text-amber-800 text-sm">Primary stopped reporting</strong>}
        {r.sessions>1&&<span className="text-amber-800">{r.sessions} sessions</span>}
      </div>
      <div className="flex flex-wrap gap-4 text-sm text-slate-600">
        <span>At refresh · Reported <strong>{age(r.seen,updated)}</strong> · {stamp(r.seen)}</span>
        <span className={gpsDelayed(r,updated)?'text-amber-800 font-semibold':''}>{gpsDelayed(r,updated)?'GPS delayed':'GPS'} · {stamp(r.fix)}</span>
        <span className={low(r)&&r.fresh?'text-red-700 font-semibold':''}>{low(r)&&r.fresh?'Low battery · ':''}{r.battery==null?'Battery unavailable':r.battery+'%'} {r.charging?'· Charging':''}</span>
      </div>
      <div className="flex flex-wrap gap-3">
       <button className={button} disabled={waiting||failed||(!r.pinned&&!r.fresh)} onClick={()=>ask({action:r.pinned?'auto':'primary',phone:r})}>{r.pinned?titles.auto:titles.primary}</button>
       <button className={button+' text-red-700'} disabled={waiting||failed} onClick={()=>ask({action:'terminate',phone:r})}>Terminate session</button>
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
