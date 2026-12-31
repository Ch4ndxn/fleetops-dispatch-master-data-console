import React,{useEffect,useState} from 'react';
import {supabase} from '../../lib/supabase';
import {getAttendance,getCenters,getRoutePlans,getTechnicians,getTickets,getVisitLogs} from '../../services/storage';
import {activityNow,summarizeActivity} from './techMonitor/activity';
import {haversineM,normEid} from './techMonitor/monitorUtils';
import type {Reading} from './techMonitor/ShiftPanel';

const day=(t:number)=>new Date(t+19800000).toISOString().slice(0,10);
const time=(s:string)=>new Date(s).toLocaleTimeString('en-IN',{timeZone:'Asia/Kolkata'});
const key=(s:string)=>s.trim().toLowerCase().replace(/_d$/,'');
const box='rounded-lg border bg-white px-3 py-2 text-sm';
const defaults={idle:30,missing:10,accuracy:50,drain:15,route:5};
const labels={idle:'Idle minutes',missing:'Signal gap (min)',accuracy:'Accuracy alert (m)',drain:'Battery loss (%/h)',route:'Route distance (km)'};
type Limits=typeof defaults;
type Samples=Record<string,Reading[]>;
function settings(){
 try{const saved=JSON.parse(localStorage.getItem('fleet.alerts.v1')||'{}');return Object.fromEntries(Object.entries(defaults).map(([k,v])=>[k,Number.isInteger(saved[k])&&saved[k]>0&&saved[k]<=1440?saved[k]:v])) as Limits}catch{return defaults}
}
export function exportSheet(name:string,rows:(string|number)[][]){
 const esc=(s:string)=>s.replace(/[&<>"']/g,c=>'&#'+c.charCodeAt(0)+';').replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g,'');
 const xml='<?xml version="1.0"?><?mso-application progid="Excel.Sheet"?><Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"><Worksheet ss:Name="FleetOps"><Table>'+
 rows.map(row=>'<Row>'+row.map(v=>'<Cell><Data ss:Type="'+(typeof v==='number'?'Number':'String')+'">'+esc(String(v))+'</Data></Cell>').join('')+'</Row>').join('')+'</Table></Worksheet></Workbook>';
 const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([xml],{type:'application/vnd.ms-excel'}));a.download=name+'-'+day(Date.now())+'.xml';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),10000);
}
type Point={lat:number;lng:number};
export function routeGap(p:Point,stops:Point[]){
 let best=Infinity;
 const x=(q:Point)=>(q.lng-p.lng)*111320*Math.cos(p.lat*Math.PI/180),y=(q:Point)=>(q.lat-p.lat)*111320;
 stops.forEach((a,i)=>{
   const b=stops[i+1]||a,dx=x(b)-x(a),dy=y(b)-y(a);
   const t=Math.max(0,Math.min(1,-(x(a)*dx+y(a)*dy)/(dx*dx+dy*dy||1)));
   best=Math.min(best,Math.hypot(x(a)+t*dx,y(a)+t*dy));
 });
 return best/1000;
}
export function assess(series:Reading[],now:number,limits:Limits,sites:ReturnType<typeof getCenters>){
 const last=series.at(-1),seen=last?Date.parse(last.seen_at):0;
 const active=!!last&&now-seen<=300000;
 const alerts:string[]=[];
 const fixes=series.filter(r=>r.fix_at&&r.lat!=null&&r.lng!=null).map(r=>({lat:r.lat!,lng:r.lng!,recorded_at:r.fix_at!,accuracy:r.accuracy}));
 const fix=fixes.at(-1);
 const mode=active?activityNow(summarizeActivity(fixes.slice(-10),sites),now):null;
 if(last&&now-seen>=limits.missing*60000)alerts.push('Reporting gap');
 if(active&&(!fix||now-Date.parse(fix.recorded_at)>300000))alerts.push('GPS delayed');
 if(active&&last?.accuracy!=null&&last.accuracy>limits.accuracy)alerts.push('Weak GPS');
 if(active&&last?.battery!=null&&last.battery<=20&&!last.charging)alerts.push('Low battery');
 let idle=0,drain:number|null=null;
 if(fix&&mode==='Idle'){
   let end=Date.parse(fix.recorded_at);
   for(let i=fixes.length-2;i>=0;i--){
     const a=fixes[i],t=Date.parse(a.recorded_at);
     if(end-t>120000||(a.accuracy??0)>50||haversineM(a.lat,a.lng,fix.lat,fix.lng)>Math.max(15,(a.accuracy??10)+(fix.accuracy??10)))break;
     idle+=(end-t)/60000;end=t;
   }
   if(idle>=limits.idle)alerts.push('Prolonged idle');
 }
 if(last?.battery!=null&&active&&!last.charging){
   for(let i=series.length-2;i>=0;i--){
     const a=series[i],ms=seen-Date.parse(a.seen_at);
     if(a.charging||a.battery==null||ms>3600000||Date.parse(series[i+1].seen_at)-Date.parse(a.seen_at)>300000)break;
     if(ms>=600000)drain=Math.max(0,Math.round((a.battery-last.battery)*3600000/ms));
   }
   if(drain!=null&&drain>=limits.drain)alerts.push('Rapid battery loss');
 }
 return {mode,alerts,active,last,fix,idle,drain};
}
export default function OperationsView({admin}:{admin:boolean}){
 const [series,setSeries]=useState<Samples>({}),[now,setNow]=useState(0),[error,setError]=useState(false);
 const [city,setCity]=useState(''),[q,search]=useState(''),[only,flag]=useState(false),[limits,setLimits]=useState(settings);
 const [version,refresh]=useState(0);
 useEffect(()=>{
  let disposed=false,busy=false;
  async function poll(){
   if(document.hidden||busy)return;
   busy=true;
   try{
    if(!supabase)throw Error();
    const {data,error}=await supabase.rpc('fleet_open_latest').abortSignal(AbortSignal.timeout(15000));
    if(disposed)return;
    if(error||!Array.isArray(data))throw Error();
    const at=Date.now();
    setSeries(prev=>{
      const next:Samples=Object.create(null);
      for(const row of data as Reading[]){
        const id=normEid(row.employee_id),old=Object.hasOwn(prev,id)?prev[id]:[];
        const last=old.at(-1);
        next[id]=last?.seen_at===row.seen_at?old:(!last||Date.parse(row.seen_at)<Date.parse(last.seen_at)?[row]:[...old.slice(-2879),row]);
      }
      return next;
    });setNow(at);setError(false);
   }catch{if(!disposed)setError(true)}finally{busy=false}
  }
  void poll();const id=window.setInterval(poll,30000);
  document.addEventListener('visibilitychange',poll);
  return ()=>{disposed=true;clearInterval(id);document.removeEventListener('visibilitychange',poll)};
 },[version]);
 const today=day(now),sites=getCenters(),tickets=getTickets(),plans=getRoutePlans(),attendance=getAttendance().filter(a=>a.date===today);
 const visits=getVisitLogs().filter(v=>day(Date.parse(v.createdAt)||0)===today).sort((a,b)=>Date.parse(b.createdAt)-Date.parse(a.createdAt));
 const people=new Map(getTechnicians().filter(t=>t.employeeId).map(t=>[normEid(t.employeeId),t]));
 const ids=new Set([...Object.keys(series),...attendance.filter(a=>['Present','Half-Day'].includes(a.status)&&!a.checkOutTime).map(a=>normEid(a.employeeId))]);
 const list=[...ids].map(id=>{
   const tech=people.get(id),att=attendance.find(a=>normEid(a.employeeId)===id);
   const name=tech?.name||att?.technicianName||id;
   const {mode,alerts,active,last,fix,idle,drain}=assess(Object.hasOwn(series,id)?series[id]:[],now,limits,sites);
   if(att&&!att.checkOutTime&&['Present','Half-Day'].includes(att.status)&&!active)alerts.push('Present · no recent GPS feed');
   if(active&&att&&['Absent','On Leave'].includes(att.status))alerts.push('Check attendance');
   const logs=visits.filter(v=>normEid(v.employeeId)===id);
   const seen=new Set(logs.map(v=>key(v.centerName)));
   const assigned=tickets.filter(t=>tech&&t.assignedTechnicianId===tech.id);
   const pending=[...new Set(assigned.filter(t=>!['Resolved','Closed'].includes(t.status)&&t.centerName&&!seen.has(key(t.centerName))).map(t=>t.centerName))];
   const closed=assigned.filter(t=>['Resolved','Closed'].includes(t.status)&&day(Date.parse(t.updatedAt)||0)===today).length;
   const plan=plans.find(p=>normEid(p.employeeId)===id&&['Confirmed','In-Transit'].includes(p.status));
   if(plan&&fix&&mode){
     const stops=[{lat:plan.startLat,lng:plan.startLng},...plan.stops.map(s=>({lat:s.latitude,lng:s.longitude}))].filter(p=>p.lat&&p.lng);
     if(stops.length>=2&&routeGap(fix,stops)>limits.route)alerts.push('Away from planned line');
   }
   const latest=logs[0];
   const length=latest?.checkInTime&&latest.checkOutTime?(Date.parse(today+'T'+latest.checkOutTime+'+05:30')-Date.parse(today+'T'+latest.checkInTime+'+05:30'))/60000:NaN;
   return {id,name,city:tech?.city||'Unknown',alerts,active,last,drain,activity:mode==='Idle'?'Idle · '+Math.floor(idle)+' min':mode|| (active?'Checking movement':'No recent feed'),
     pending,closed,visited:seen.size,dc:latest?latest.centerName+' · '+time(latest.createdAt)+(length>=0?' · '+Math.round(length)+' min':''):'No visit logged'};
 }).sort((a,b)=>Number(b.active)-Number(a.active)||b.alerts.length-a.alerts.length);
 const shown=list.filter(r=>(!city||r.city===city)&&(!only||r.alerts.length)&&[r.id,r.name].join(' ').toLowerCase().includes(q.trim().toLowerCase()));
 return <section className="space-y-3 rounded-xl border bg-slate-50 p-4">
 <header className="flex flex-wrap gap-2 items-center"><h2 className="font-bold grow">Technician overview</h2>
 <button className={box} onClick={()=>refresh(v=>v+1)}>Update overview</button>
 {admin&&<button className={box} disabled={!now||error} onClick={()=>exportSheet('Operations',[['Employee','Name','City','Activity','Last report IST','Battery %','Accuracy m','Alerts','DCs visited','Last visit','Pending DCs','Closed or resolved updated today'],...shown.map(r=>[r.id,r.name,r.city,r.activity,r.last?time(r.last.seen_at):'',r.last?.battery??'',r.last?.accuracy??'',r.alerts.join(', '),r.visited,r.dc,r.pending.join(', '),r.closed])])}>Excel report</button>}</header>
 {error&&<p role="alert">Overview unavailable. Previous readings may be outdated.</p>}
 <p className="text-xs text-slate-600">{now?'Updated '+time(new Date(now).toISOString())+' IST · every 30s':'Connecting…'} · One GPS feed per technician plus staff marked present today. A missing feed does not establish absence.</p>
 <div className="flex gap-2 flex-wrap items-center">
 <input className={box+' min-w-0 grow'} aria-label="Find technician" placeholder="Name or employee ID" value={q} onChange={e=>search(e.target.value)}/>
 <select className={box} aria-label="City" value={city} onChange={e=>setCity(e.target.value)}><option value="">All cities</option>{[...new Set(list.map(r=>r.city))].sort().map(c=><option key={c}>{c}</option>)}</select>
 <label className="text-sm"><input type="checkbox" checked={only} onChange={e=>flag(e.target.checked)}/> Alerts only</label></div>
 {admin&&<details className="text-sm"><summary className="cursor-pointer font-semibold">Alert settings for this browser</summary>
 <div className="flex flex-wrap gap-3 my-3">{(Object.keys(labels) as (keyof Limits)[]).map(k=><label key={k}>{labels[k]}<input className={box+' w-24 block'} type="number" min="1" max="1440" value={limits[k]} onChange={e=>{const next={...limits,[k]:Math.max(1,Math.min(1440,Math.round(+e.target.value)))};setLimits(next);localStorage.setItem('fleet.alerts.v1',JSON.stringify(next))}}/></label>)}</div></details>}
 {now>0&&!shown.length&&<p>No matching technicians.</p>}
 <div className="grid lg:grid-cols-2 gap-3 max-h-[32rem] overflow-auto">{shown.map(r=><article key={r.id} className="bg-white rounded-xl border p-3 space-y-1 text-sm break-words">
 <div className="flex flex-wrap justify-between gap-2"><strong>{r.name}</strong><span className={r.active?'text-emerald-800 font-semibold':'text-slate-500'}>{r.activity}</span></div>
 <p className="text-xs">{r.city} · {r.id} · {r.last?'Report '+time(r.last.seen_at)+' IST':'No GPS report'}</p>
 {r.last&&<p>GPS {r.last.fix_at?time(r.last.fix_at):'—'} · {r.last.accuracy!=null?'±'+Math.round(r.last.accuracy)+' m':'Accuracy unknown'} · {r.last.battery??'—'}% {r.drain!=null?' · −'+r.drain+'%/h':''}</p>}
 {r.alerts.length>0&&<p className="text-amber-900 bg-amber-50 p-2 rounded">{r.alerts.join(' • ')}</p>}
 <p>Today · {r.visited} DCs visited · {r.closed} closed/resolved tickets updated</p><p>Last DC · {r.dc}</p>
 {r.pending.length>0&&<details><summary className="cursor-pointer text-blue-800">{r.pending.length} assigned DCs without a visit today</summary>{r.pending.join(', ')}</details>}
 </article>)}</div>
 <p className="text-xs text-slate-600">Movement, idle time and battery trends use reports observed while this page is open. Gaps can interrupt estimates. Route alerts use straight lines between confirmed stops. Visit duration needs check-in and check-out times.</p>
 </section>
}
