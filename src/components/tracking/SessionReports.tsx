import React,{useEffect,useState} from 'react';
import {supabase} from '../../lib/supabase';
import {getTechnicians} from '../../services/storage';
import {exportSheet} from './OperationsView';

type History={employee:string;ref:string;first_seen:string;last_seen:string};
type Report={hours:number;days:number;events:{at:string;employee:string;ref:string;action:string}[];history:History[];distance:{employee:string;km:number;jumps:number}[]};
const stamp=(iso:string)=>new Date(iso).toLocaleString('en-IN',{timeZone:'Asia/Kolkata'});
const box='rounded-lg border bg-white p-2 text-sm disabled:opacity-50';
const hex=(bytes:Uint8Array)=>Array.from(bytes,b=>b.toString(16).padStart(2,'0')).join('');
const duration=(h:History)=>{
 const s=Math.floor((Date.parse(h.last_seen)-Date.parse(h.first_seen))/1000);
 return s?Math.floor(s/3600)+'h '+Math.floor(s%3600/60)+'m '+s%60+'s':'One report';
};
export default function SessionReports({secret,updated,lock}:{secret:{current:string};updated:number;lock:()=>void}){
 const [report,set]=useState<Report|null>(null),[message,note]=useState(''),[search,find]=useState('');
 const [pending,wait]=useState(false),[candidate,generate]=useState('');
 const [draft,edit]=useState<{hours:number;days:number}|null>(null);
 async function run(mode:'read'|'settings'|'rotate',signal?:AbortSignal){
   const code=secret.current;
   if(!code||!supabase)return;
   if(mode!=='read')wait(true);
   try{
     const digest=mode==='rotate'?hex(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(candidate)))):null;
     if(!secret.current||secret.current!==code)return;
     const {data,error}=await supabase.rpc('fleet_session_insights',{p_code:code,p_mode:mode,p_digest:digest,p_hours:draft?.hours??null,p_days:draft?.days??null}).abortSignal(signal??AbortSignal.timeout(15000));
     if(signal?.aborted||secret.current!==code)return;
     if(error?.code==='42501'){lock();return}
     if(error||!data)throw Error();
     if(mode==='rotate'){lock();return}
     set(data as Report);if(mode==='settings'){edit(null);note('Settings saved.')}else note('');
   }catch{if(!signal?.aborted)note('Could not verify the result. Refresh before retrying.')}
   finally{if(mode!=='read')wait(false)}
 }
 useEffect(()=>{
   if(pending)return;
   const controller=new AbortController();
   void run('read',controller.signal);
   return ()=>controller.abort();
 },[updated,pending]);
 const names=new Map(getTechnicians().map(t=>[t.employeeId?.trim().toUpperCase(),t.name]));
 const match=(e:string,ref='')=>[e,names.get(e),ref].join(' ').toLowerCase().includes(search.trim().toLowerCase());
 const history=report?.history.filter(r=>match(r.employee,r.ref))||[];
 const distance=report?.distance.filter(r=>match(r.employee))||[];
 const prefs=draft||report;
 return <section className="border rounded-xl bg-white p-4 space-y-3 text-sm">
 <h2 className="font-semibold text-base">Reports &amp; admin settings</h2>
 {message&&<p role="status">{message}</p>}
 {!report&&!message&&<p>Loading reports…</p>}
 {report&&prefs&&<>
 <input className={box+' w-full'} placeholder="Filter reports by name, ID or session" aria-label="Filter reports" value={search} onChange={e=>find(e.target.value)}/>
 <details><summary className="cursor-pointer font-medium">Session history · {report.days} days · {history.length}</summary>
 <p className="my-2">Up to 500 recent sessions. Duration spans the first and last available reports, including gaps. Older APKs may have only 24 hours or a single sample.</p>
 <button className={box} onClick={()=>exportSheet('Sessions',[['Employee','Name','Session','First IST','Last IST','Observed span'],...history.map(h=>[h.employee,names.get(h.employee)||'',h.ref,stamp(h.first_seen),stamp(h.last_seen),duration(h)])])}>Export Excel XML</button>
 <div className="max-h-64 overflow-auto">{history.map(h=><div className="py-2 border-b" key={h.employee+h.ref}><strong>{names.get(h.employee)||h.employee} · {h.ref}</strong> · {duration(h)}<br/>{stamp(h.first_seen)} – {stamp(h.last_seen)} IST</div>)}</div></details>
 <details><summary className="cursor-pointer font-medium">Distance &amp; GPS jumps today · {distance.length}</summary>
 <p>Estimates from saved fixes up to two minutes apart in the same session. Skips noise and speeds over 162 km/h. Jumps over 200 m at those speeds need review. Gaps can reduce totals.</p>
 {!distance.length&&<p>Not enough paired fixes.</p>}
 {distance.map(r=><p key={r.employee}>{names.get(r.employee)||r.employee} · {r.km} km · {r.jumps} jumps</p>)}</details>
 <details><summary className="cursor-pointer font-medium">Admin action log · last 100</summary>
 <div className="max-h-52 overflow-auto">{report.events.filter(e=>match(e.employee,e.ref)).map((e,i)=><p key={i} className="border-b py-2">{stamp(e.at)} IST · {e.action} · {e.employee} {e.ref}</p>)}
 {!report.events.length&&<p>No actions recorded.</p>}</div></details>
 <details><summary className="cursor-pointer font-medium">Automatic termination &amp; history window</summary>
 <p className="my-2">Every 15 minutes, permanently end unpinned sessions older than the selected reporting gap. This affects existing sessions too. A new shift can reconnect. The history window changes this report only.</p>
 <div className="flex gap-3 flex-wrap">
 <label>Auto end <select className={box} value={prefs.hours} onChange={e=>edit({days:prefs.days,hours:+e.target.value})}>{[0,2,4,8,12].map(n=><option key={n} value={n}>{n?n+' hours':'Off'}</option>)}</select></label>
 <label>History <select className={box} value={prefs.days} onChange={e=>edit({hours:prefs.hours,days:+e.target.value})}>{[1,2,3,4,5,6,7].map(n=><option key={n} value={n}>{n}d</option>)}</select></label>
 <button className={box} disabled={!draft||pending} onClick={()=>{if(window.confirm('Apply these settings across FleetOps? '+(prefs.hours?'Unpinned sessions silent for '+prefs.hours+' hours will be ended.':'Automatic termination will be off.')))void run('settings')}}>Save settings</button>
 </div></details>
 <details onToggle={e=>{if(!e.currentTarget.open)generate('')}}><summary className="cursor-pointer font-medium">Change admin code</summary>
 {candidate?<div className="space-y-2 p-2"><p>Save the new code securely before confirming. The previous code will stop working immediately and the panel will lock.</p>
 <code className="break-all select-all">{candidate}</code><br/>
 <button className={box} disabled={pending} onClick={()=>{if(window.confirm('Saved the new code? Replace the current admin code now?'))void run('rotate')}}>Replace code and lock</button>
 <button className={box} disabled={pending} onClick={()=>generate('')}>Cancel</button></div>:<button className={box} disabled={pending} onClick={()=>generate(hex(crypto.getRandomValues(new Uint8Array(16))))}>Generate new code</button>}</details>
 </>}
 </section>
}
