import React,{useState,useEffect,useRef} from 'react';
import {supabase} from '../../lib/supabase';
import PhoneApproval from './PhoneApproval';
import TicketStock from './TicketStock';

export type Stock={city:string;code:string;name:string;hand:number;carried:number;incoming:number;used:number;target:number|null;issue:string;version:number;fractional:boolean};
type Movement={at:string;city:string;sku:string;event:string;actor:string;delta:number;balance:number;details:string};

const input='rounded-lg border border-slate-300 p-2 text-sm bg-white text-slate-900';
const button='bg-slate-900 text-white text-sm rounded-lg px-4 py-2 disabled:opacity-50';
const refill=(r:Stock)=>r.target===null||r.issue?null:Math.max(0,Math.round((r.target-r.hand-r.incoming)*1000)/1000);
const state=(r:Stock)=>r.issue?'Check balance':r.hand===0?'Out of stock':refill(r)?'Reorder':'Available';
const modes=['Receive','Receive shipment','Stock count','Set in transit','Set target'];
const hints=['Add a new receipt to stock on hand.','Move units from in transit to on hand.','Replace the balance with the verified physical count.','Set the total quantity still on its way.','Set the desired balance for reorder calculations.'];
async function call(args:Record<string,unknown>){
  if(!supabase)throw Error('Database connection unavailable.');
  const {data,error}=await supabase.rpc('fleet_stock_console',{p:args});
  if(error)throw Error(error.message);
  return data;
}
type Phone={id:string;employee:string;name:string;city:string;requested:string;approved:string|null};
type Held={name:string;employee:string;city:string;sku:string;part:string;held:number};
function StaffPanel({time}:{time:string}){
  const [phones,setPhones]=useState<Phone[]>([]),[bags,setBags]=useState<Held[]>([]),[error,warn]=useState('');
  const [revision,bump]=useState(0),[busy,setBusy]=useState(false);
  useEffect(()=>{
    let live=true;
    Promise.all([call({action:'phones'}),call({action:'bags'})]).then(([p,b])=>{
      if(live){setPhones(p);setBags(b);warn('');}
    }).catch(e=>{if(live)warn(e.message);});
    return ()=>{live=false;};
  },[time,revision]);
  async function change(p:Phone,action:'approve'|'remove'){
    if(!window.confirm((action==='approve'?'Approve':'Remove')+' '+p.name+' · '+p.id.slice(0,8).toUpperCase()+'?'))return;
    setBusy(true);
    try{await call({action,id:p.id});bump(v=>v+1);}catch(e){warn((e as Error).message);}finally{setBusy(false);}
  }
  return <div className="space-y-3 text-sm">
    {error&&<p role="alert">{error}</p>}
    <details className="rounded-xl border bg-white p-4">
      <summary className="cursor-pointer font-semibold">Phone approvals · {phones.filter(p=>!p.approved).length} pending</summary>
      <p className="py-3">Check the reference on the technician’s phone before approving. Remove lost or replaced devices.</p>
      {!phones.length&&<p>No phone requests.</p>}
      {phones.map(p=><div key={p.id} className="flex flex-wrap items-center gap-3 py-2 border-t">
        <strong>{p.id.slice(0,8).toUpperCase()}</strong>
        <span className="grow">{p.name} · {p.employee} · {p.city} · {new Date(p.requested).toLocaleString()}</span>
        {p.approved?<span>Approved</span>:<button disabled={busy} className={button} onClick={()=>change(p,'approve')}>Approve</button>}
        <button disabled={busy} className={input} onClick={()=>change(p,'remove')}>Remove</button>
      </div>)}
    </details>
    <details className="rounded-xl border bg-white p-4">
      <summary className="cursor-pointer font-semibold">Technician bags · {new Set(bags.map(x=>x.employee)).size} carrying parts</summary>
      {!bags.length&&<p className="mt-3">No parts checked out.</p>}
      {bags.map(b=><div className="py-2 border-t" key={JSON.stringify([b.employee,b.city,b.sku])}>
        {b.name} · {b.employee} · {b.city} · {b.part} ({b.sku}) · <b>{b.held}</b>
      </div>)}
    </details>
  </div>;
}
function Login({signed}:{signed:boolean}){
 const [email,setEmail]=useState(''),[message,note]=useState(''),[busy,wait]=useState(false);
 if(signed)return <button className={input} onClick={()=>void supabase?.auth.signOut({scope:'local'})}>Sign out</button>;
 return <details className="text-sm">
  <summary className="cursor-pointer font-semibold">Staff sign in</summary>
  <form className="flex flex-wrap gap-2 mt-2" onSubmit={async e=>{
    e.preventDefault();if(!supabase)return;
    wait(true);
    try{
      const {error}=await supabase.auth.signInWithOtp({email:email.trim(),options:{emailRedirectTo:window.location.origin+'/'}});
      note(error?error.message:'Check your email. Open the sign-in link, then return to Spare Inventory.');
    }catch{note('Could not send the sign-in email.');}finally{wait(false);}
  }}>
    <input className={input} type="email" value={email} required placeholder="Staff email" onChange={e=>setEmail(e.target.value)}/>
    <button className={button} disabled={busy}>Email sign-in link</button>
  </form>
  <p className="max-w-sm">{message}</p>
 </details>;
}

export function useDatabaseStock(){
  const [rows,setRows]=useState<Stock[]>([]),[time,updated]=useState(''),[error,warn]=useState('');
  const [staff,allow]=useState(false),[signed,setSigned]=useState(false),[feed,status]=useState('');
  const [revision,bump]=useState(0);
  const refresh=()=>bump(v=>v+1);
  useEffect(()=>{
    try{sessionStorage.removeItem('fleet.inventory.manager.v1');}catch{}
    const sub=supabase?.auth.onAuthStateChange((_,session)=>{setSigned(!!session);allow(false);refresh();});
    return ()=>sub?.data.subscription.unsubscribe();
  },[]);
  useEffect(()=>{
    let active=true,timer=0;
    async function load(){
      try{
        const data=await call({action:'read'});
        if(!Array.isArray(data?.rows))throw Error('No stock data returned.');
        if(!active)return;
        setRows(data.rows);updated(new Date(data.at).toLocaleTimeString());allow(data.staff===true);warn('');
        const sync=data.sync;
        status(sync?.last?('Vendor sync · '+new Date(sync.last).toLocaleString()+
          (sync.failed||Date.now()-Date.parse(sync.last)>180000?' · Delayed, using saved balances':'')+
          (sync.ignored?' · Unmatched rows: '+sync.ignored:'')):'Awaiting first sync');
      }catch(e){
        if(!active)return;
        warn((e as Error).message);setRows([]);updated('');allow(false);
      }finally{if(active)timer=window.setTimeout(load,30000);}
    }
    void load();
    return ()=>{active=false;window.clearTimeout(timer);};
  },[revision]);
  const access=<div className="flex flex-wrap items-center gap-3 text-sm">
     <div className="text-slate-600">{time?'Updated '+time+' · refreshes every 30 seconds':error?'Stock unavailable':'Connecting to Supabase…'}
     <div className="text-xs">{feed}</div></div>
     <button className="underline" onClick={refresh}>Refresh</button>
     {signed&&!staff&&time&&<span>View only</span>}
     <Login signed={signed}/>
     {error&&<span role="alert" className="text-red-700">{error}</span>}
  </div>;
  return {staff,access,rows,refresh,time};
}
function download(data:(number|string|null)[][]){
  const csv=data.map(row=>row.map(val=>{
    const str=String(val??'');
    return '"'+(typeof val==='string'&&/^\s*[=+@-]/.test(str)?"'":'')+str.replace(/"/g,'""')+'"';
  }).join(',')).join('\r\n');
  const a=document.createElement('a');
  a.href=URL.createObjectURL(new Blob(['\ufeff'+csv],{type:'text/csv;charset=utf-8'}));
  a.download='FleetOps-inventory.csv';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),1000);
}

export default function DatabaseStock(){
 const db=useDatabaseStock();
 return <section className="space-y-4 text-slate-900">
  <header className="flex flex-wrap justify-between gap-3 items-center bg-white border rounded-xl p-4">
    <div><h2 className="font-bold text-xl">Spare inventory</h2><p className="text-sm text-slate-600">Shared with the technician Spare Bag</p></div>
    {db.access}
  </header>
  <PhoneApproval />
  {db.staff&&<StaffPanel time={db.time}/>}
  {db.time&&<Console key={String(db.staff)} db={db}/>}
 </section>;
}
function Console({db}:{db:ReturnType<typeof useDatabaseStock>}){
 const [city,choose]=useState(''),[search,find]=useState(''),[mode,filter]=useState('All'),[edit,select]=useState<Stock|null>(null);
 const [history,show]=useState(false),[log,setLog]=useState<Movement[]>([]),[error,warn]=useState(''),[notice,notify]=useState('');
 const [action,setAction]=useState(modes[0]),[saving,setSaving]=useState(false);
 const request=useRef('');
 const cities=[...new Set(db.rows.map(r=>r.city))].sort();
 const local=db.rows.filter(r=>!city||r.city===city);
 const match=(...str:string[])=>str.join(' ').toLowerCase().includes(search.toLowerCase().trim());
 const visible=local.filter(r=>match(r.name,r.code,r.city)&&(mode==='All'||(mode==='Reorder'?(refill(r)??0)>0:mode==='Target unset'?r.target===null:state(r)===mode)));
 const movements=log.filter(r=>match(r.city,r.sku,r.details,r.actor,r.event));
 useEffect(()=>{
   if(!history||!db.staff)return;
   let active=true;
   setLog([]);
   call({action:'history',city}).then(v=>{if(active){setLog(v);warn('');}}).catch(e=>{if(active)warn(e.message);});
   return ()=>{active=false;};
 },[db.staff,history,city,db.time]);
 const heading=history?['Date','City','SKU','Event','By','Change','Balance','Reference']:['City','Part','SKU','City available','In bags','In transit','Used · 30 days','Target','Reorder qty','Status'];
 const data=history?movements.map(r=>[new Date(r.at).toLocaleString(),r.city,r.sku,r.event,r.actor,r.delta,r.balance,r.details]):
 visible.map(r=>[r.city,r.name,r.code,r.hand,r.carried,r.incoming,r.used,r.target,refill(r),state(r)]);
 return <>
 <div className="flex flex-wrap gap-2">
   <select value={city} onChange={e=>choose(e.target.value)} aria-label="Stock city" className={input}><option value="">All cities</option>{cities.map(c=><option key={c}>{c}</option>)}</select>
   <input className={input+' grow'} placeholder={history?'Ticket, vehicle, technician or SKU':'Part name or SKU'} value={search} onChange={e=>find(e.target.value)}/>
   {!history&&<select value={mode} onChange={e=>filter(e.target.value)} aria-label="Stock status" className={input}>{['All','Out of stock','Reorder','Check balance','Target unset'].map(s=><option key={s}>{s}</option>)}</select>}
   {db.staff&&<button className={button} onClick={()=>{show(!history);find('');warn('');}}>{history?'View stock':'Movement log'}</button>}
   <button className={input} onClick={()=>download([heading,...data])}>Export CSV</button>
 </div>
 <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
   {[['In stock',local.filter(r=>r.hand>0).length],['Out of stock',local.filter(r=>r.hand===0).length],['Reorder',local.filter(r=>refill(r)).length],['Check balance',local.filter(r=>r.issue).length]].map(([label,value])=>
    <div className="p-4 bg-white border rounded-xl" key={label}><div className="text-slate-500 text-xs">{label}</div><b className="text-2xl">{value}</b></div>)}
 </div>
 {!history&&<TicketStock rows={db.rows} city={city}/>}
 <p className="text-sm text-slate-600">{history?'Latest 500 movements for this selection. Technician usage includes ticket and vehicle.':'City available excludes carried parts. Record each receipt in one system only. Reorder quantity is the target less on-hand and incoming units. A dash means the target is unset or the balance needs checking.'}</p>
 {notice&&<p role="status" className="text-emerald-800">{notice}</p>}
 {error&&!edit&&<p role="alert" className="text-red-700">{error}</p>}
 <div className="overflow-auto max-h-[58vh] border rounded-xl bg-white"><table className="text-left text-sm whitespace-nowrap w-full">
  <thead className="sticky top-0 bg-slate-100"><tr>{heading.map(h=><th className="p-3" key={h}>{h}</th>)}{db.staff&&!history&&<th>Action</th>}</tr></thead>
  <tbody>{data.map((row,i)=><tr className="border-t" key={i}>{row.map((v,j)=><td key={j} className={'p-3 '+(v==='Out of stock'||v==='Check balance'?'text-red-700':'')}>{v??'—'}</td>)}
   {db.staff&&!history&&<td><button className="px-3 text-blue-700 font-semibold" onClick={()=>{request.current=crypto.randomUUID();select(visible[i]);setAction(modes[0]);warn('');notify('');}}>Update</button></td>}</tr>)}</tbody>
 </table>{!data.length&&<p className="p-4">No matching entries.</p>}</div>
 {edit&&<div className="fixed inset-0 z-[1100] bg-black/40 grid place-items-center p-4">
  <form role="dialog" aria-label="Update city stock" className="bg-white p-6 space-y-4 max-w-md rounded-xl max-h-full overflow-auto" onSubmit={async e=>{
    e.preventDefault();if(saving)return;
    const values=new FormData(e.currentTarget);
    const payload={request:request.current,action,city:edit.city,sku:edit.code,version:edit.version,quantity:String(values.get('quantity')),ref:String(values.get('ref')).trim()};
    setSaving(true);warn('');
    try{const result=await call(payload);notify(edit.name+' · '+edit.city+' · Balance '+result.balance);select(null);db.refresh();}
    catch(ex){warn((ex as Error).message+' Check the movement log if the connection was interrupted.');}
    finally{setSaving(false);}
  }}>
   <h3 className="font-bold">{edit.name} · {edit.city}</h3>
   <p className="text-sm">{edit.code} · On hand {edit.hand} · In transit {edit.incoming}</p>
   <select disabled={saving} className={input+' w-full'} value={action} onChange={e=>setAction(e.target.value)}>{modes.map(m=><option key={m}>{m}</option>)}</select>
   <p className="text-sm">{hints[modes.indexOf(action)]}</p>
   <input className={input+' w-full'} required type="number" min={0} step={edit.fractional?0.001:1} name="quantity" placeholder="Quantity"/>
   <input className={input+' w-full'} required maxLength={180} name="ref" placeholder="Receipt number or reason"/>
   {error&&<div role="alert" className="text-red-700 text-sm">{error}</div>}
   <div className="flex gap-3"><button type="button" className={input} disabled={saving} onClick={()=>{select(null);warn('');db.refresh();}}>Cancel</button>
    <button disabled={saving} className={button}>Save update</button></div>
  </form>
 </div>}
 </>;
}
