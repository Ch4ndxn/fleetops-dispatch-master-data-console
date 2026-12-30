import TicketStock from './TicketStock';
import {sheetFeed} from './sheetFeed';
import React,{useEffect,useState} from 'react';
import {supabase} from '../../lib/supabase';
import {InventoryPage} from './InventoryPage';

type Row={city:string;code:string;name:string;unit:string;issue:string;hand:number|null;incoming:number|null;used:number|null;qty:number|null;planned:number|null;rate:number|null};
type Feed={time:string;data:{days:number;rows:Row[]}};
const field='border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white';
const action='rounded-lg px-4 py-2 text-sm font-semibold bg-slate-900 text-white disabled:opacity-40';

function download(lines:Row[]){
 const csv=[['City','Code','Part','Unit','On hand','In transit','Refill'],...lines.map(r=>[r.city,r.code,r.name,r.unit,r.hand,r.incoming,r.qty])]
 .map(row=>row.map(v=>'"'+String(v).replace(/^\s*[=+@-]/,"'$&").replace(/"/g,'""')+'"').join(',')).join('\r\n');
 const a=document.createElement('a');
 a.href=URL.createObjectURL(new Blob(['\ufeff'+csv],{type:'text/csv;charset=utf-8'}));
 a.download='fleetops-refill.csv';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),1000);
}

export default function VendorInventory(){
 const [manual,setManual]=useState(false);
 return <div className="space-y-4">
 <nav className="flex gap-2">{['Vendor sheet','Manual stock & ticket demand'].map((s,i)=>
 <button key={s} className={manual===Boolean(i)?action:field} onClick={()=>setManual(Boolean(i))}>{s}</button>)}</nav>
 {manual?<InventoryPage/>:<Vendor/>}</div>
}

function Vendor(){
 const [sheet,connect]=useState(()=>localStorage.getItem('fleet.vendorSheet')||'');
 const [token,key]=useState(''),[archive,date]=useState(''),[refresh,reload]=useState(0);
 const [feed,set]=useState<Feed|null>(null),[message,msg]=useState('');
 const [city,choose]=useState(''),[q,search]=useState(''),[mode,filter]=useState('Reorder');
 useEffect(()=>{
   if(!token&&!sheet)return;
   let live=true, busy=false;
   async function load(){
     if(busy)return;
     busy=true;
     try{
       if(sheet){
         const data=await sheetFeed(sheet);
         if(live){set({time:new Date().toISOString(),data});msg('')}
         return;
       }
       if(!supabase)return;
       const {data,error}=await supabase.rpc('fleet_inventory_read',{token,archive:archive||null});
       if(!live)return;
       if(error)throw error;
       set(data);msg(data?'':'No snapshot found. Check the sync or selected date.');
     }catch(err){if(live){set(null);msg(sheet?'Google Sheets import failed. '+(err instanceof Error?err.message:'Check link access.'):'Cannot load inventory. Check the read key, database setup and connection.')}}
     finally{busy=false}
   }
   load();const timer=setInterval(load,sheet?300000:60000);
   return ()=>{live=false;clearInterval(timer)}
 },[sheet,token,archive,refresh]);
 if(!token&&!sheet)return <div className="space-y-5 bg-white p-6 rounded-xl">
 <h2 className="text-xl font-bold">Connect vendor inventory</h2>
 <form className="space-y-3" onSubmit={e=>{
   e.preventDefault();
   const id=String(new FormData(e.currentTarget).get('url')).trim().match(/^https:\/\/docs\.google\.com\/spreadsheets\/d\/([a-zA-Z0-9_-]{20,120})(?:[/?#]|$)/)?.[1];
   if(!id){msg('Enter a Google Sheets link.');return}
   localStorage.setItem('fleet.vendorSheet',id);connect(id);msg('');
 }}>
 <p>Use a sheet already readable by link. This browser remembers the sheet ID and refreshes every five minutes while open.</p>
 <input className={field+' w-full'} name="url" type="url" required placeholder="Paste Google Sheets link"/>
 <button className={action}>Connect sheet</button>
 {message&&<p>{message}</p>}</form>
 {supabase&&<details><summary>Private Supabase snapshots</summary>
 <form className="mt-3" onSubmit={e=>{e.preventDefault();key(String(new FormData(e.currentTarget).get('key')).trim());msg('')}}>
 <input name="key" type="password" placeholder="Inventory read key" required className={field}/> <button className={action}>Open stock</button></form></details>}</div>
 const rows=feed?.data.rows||[];
 const matched=rows.filter(r=>(!city||city===r.city)&&(r.code+' '+r.name).toLowerCase().includes(q.trim().toLowerCase()));
 const ready=matched.filter(r=>!r.issue&&Number(r.qty)>0);
 const held=matched.filter(r=>r.issue);
 const shown=mode==='Reorder'?ready:mode==='Verify'?held:mode==='Planned'?matched.filter(r=>Number(r.planned)>0):mode==='In transit'?matched.filter(r=>Number(r.incoming)>0):mode==='Out of stock'?matched.filter(r=>r.hand===0):matched;
 const stale=!feed||Date.now()-Date.parse(feed.time)>900000;
 const sum=(a:Row[])=>a.reduce((s,r)=>s+(r.qty||0),0);
 return <section className="space-y-4 text-slate-800">
 <div className="flex flex-wrap items-center gap-3"><h2 className="font-bold text-xl mr-auto">City inventory</h2>
 {!sheet&&<label>Snapshot (IST) <input type="date" className={field} value={archive} onChange={e=>{set(null);date(e.target.value)}}/></label>}
 <button className={field} onClick={()=>reload(refresh+1)}>{sheet?'Refresh sheet':'Refresh'}</button>
 <button className={field} onClick={()=>{localStorage.removeItem('fleet.vendorSheet');connect('');key('');set(null);msg('')}}>{sheet?'Disconnect':'Lock'}</button></div>
 {!feed?<p>{message||'Loading inventory…'}</p>:<>
 <p className={archive||stale?'text-amber-800':'text-emerald-700'}>{archive?'Historical snapshot':stale?'Sync overdue':'Last sync'} · {new Date(feed.time).toLocaleString('en-IN',{timeZone:'Asia/Kolkata'})} IST · Usage over {feed.data.days} days</p>
 <div className="flex flex-wrap gap-2"><select className={field} value={city} onChange={e=>choose(e.target.value)}><option value="">All cities</option>{Array.from(new Set(rows.map(r=>r.city))).map(c=><option key={c}>{c}</option>)}</select>
 <input className={field} placeholder="Part name or code" value={q} onChange={e=>search(e.target.value)}/>
 <select className={field} value={mode} onChange={e=>filter(e.target.value)}>{['Reorder','Verify','All stock','Out of stock','In transit','Planned'].map(m=><option key={m}>{m}</option>)}</select>
 <button className={action} disabled={!!archive||stale||!ready.length||mode!=='Reorder'} onClick={()=>{if(Date.now()-Date.parse(feed.time)<=900000)download(ready);else reload(refresh+1)}}>Export refill CSV</button></div>
 {!archive&&!stale&&<TicketStock rows={rows} city={city}/>}
 <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">{[['Vendor refill',sum(matched)],['Ready for review',sum(ready)],['Held for checks',sum(held)],['Refill lines to review',ready.length]].map(([label,value])=><div key={label} className="rounded-xl bg-white p-4 border border-slate-200"><div className="text-sm text-slate-500">{label}</div><strong className="text-2xl">{value}</strong></div>)}</div>
 <p className="text-sm">{shown.length} rows · Refill uses the vendor’s immediate recommendation. Planned orders are separate. A dash indicates missing data.</p>
 <div className="overflow-auto max-h-[58vh] rounded-xl border bg-white"><table className="w-full text-sm text-left whitespace-nowrap">
 <thead className="sticky top-0 bg-slate-100"><tr>{['City','Spare part','On hand','In transit','Used','Days left','Refill','Planned','Status'].map(h=><th className="p-3" key={h}>{h}</th>)}</tr></thead>
 <tbody>{shown.map(r=><tr key={r.city+r.code} className="border-t">
 <td className="p-3">{r.city}</td><td className="p-3">{r.name}<div className="text-xs text-slate-500">{r.code} · {r.unit}</div></td>
 {[r.hand,r.incoming,r.used,r.used&&r.used>0&&r.hand!==null&&r.hand>=0?(r.hand*feed.data.days/r.used).toFixed(1):null,r.qty,r.planned].map((v,i)=><td className="p-3" key={i}>{v??'—'}</td>)}
 <td className={r.issue?'text-red-700 p-3':r.qty?'text-amber-700 p-3':'p-3'}>{r.issue||(r.qty?'Reorder':r.hand===0?'Zero stock':'No refill')}</td></tr>)}</tbody></table></div>
 </>}</section>
}
