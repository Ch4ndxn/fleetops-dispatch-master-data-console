import React,{useEffect,useState} from 'react';
import {getTickets,getCenters,subscribeToDataChanges} from '../../services/storage';
import type {Ticket,Center} from '../../types';
import {splitSpares} from './inventoryLogic';

type Stock={city:string;code:string;name:string;hand:number|null;incoming:number|null;issue:string};
const key=(x?:string)=>(x||'').toLowerCase().replace(/[^a-z0-9]/g,'');
const aliases:Record<string,string>={haryana:'delhincr',bengaluru:'bangalore',delhi:'delhincr',gurgaon:'delhincr',gurugram:'delhincr',noida:'delhincr',faridabad:'delhincr',ghaziabad:'delhincr',chandigarh:'tricitypunjab',mohali:'tricitypunjab',panchkula:'tricitypunjab',tricity:'tricitypunjab'};
const cityKey=(s?:string)=>aliases[key(s)]||key(s);
const families:Record<string,RegExp>={
 battery:/^battery\s+\d/i,motor:/^motor\s/i,controller:/^controller\b/i,
 tyre:/^tyres?\b/i,tyres:/^tyres?\b/i,brake:/\bbrake\b/i,
 charger:/^battery charger/i,batterycharger:/^battery charger/i,display:/display/i,
 differential:/^differential/i,ignition:/ignition/i,throttle:/throttle/i
};
const count=(a:{ticket:Ticket}[])=>new Set(a.map(x=>x.ticket.id)).size;
export function ticketStock(rows:Stock[],tickets:Ticket[],centers:Center[]){
 const byCity=new Map<string,Stock[]>();
 for(const r of rows){
   const c=cityKey(r.city);
   if(!byCity.has(c))byCity.set(c,[]);
   byCity.get(c)!.push(r);
 }
 const result:{ticket:Ticket;city:string;spare:string;matches:Stock[];status:string;reason:string}[]=[];
 for(const ticket of tickets){
   if(/^(closed|resolved|cancelled|canceled)$/i.test(ticket.status.trim()))continue;
   const raw=ticket.affectedSpare?.trim()||'';
   const parts=splitSpares(raw).filter(s=>key(s)&&!['na','none','nil','notapplicable'].includes(key(s)));
   if(!parts.length&&ticket.status==='Pending Spares')parts.push('Unspecified');
   if(!parts.length)continue;
   const location=cityKey(ticket.location);
   const centerCities=new Set(centers.filter(c=>key(c.name)===key(ticket.centerName)&&key(c.name)).map(c=>cityKey(c.city)).filter(c=>byCity.has(c)));
   if(byCity.has(location))centerCities.add(location);
   const local=centerCities.size===1?byCity.get([...centerCities][0])||[]:[];
   const city=local[0]?.city||'City unverified';
   for(const spare of new Set(parts)){
     const k=key(spare.replace(/\s+issue$/i,''));
     const exact=local.filter(r=>key(r.code)===k||key(r.name)===k);
     const matches=exact.length?exact:local.filter(r=>families[k]?.test(r.name));
     const valid=(r:Stock)=>!r.issue&&r.hand!==null&&r.hand>=0;
     const confirmed=exact.length===1&&valid(exact[0]);
     const zero=matches.length>0&&matches.every(r=>valid(r)&&r.hand===0);
     const status=confirmed?(zero?'Out of stock':'In stock'):zero?'All variants at zero':'Verify';
     const reason=confirmed?'':!local.length?'Check ticket city and centre':!matches.length?'Confirm part code':exact.length===1?'Check inventory record':'Confirm model';
     result.push({ticket,spare,city,matches,status,reason});
   }
 }
 return result;
}

export default function TicketStock({rows,city}:{rows:Stock[];city:string}){
 const [rev,bump]=useState(0),[view,change]=useState('Needs attention'),[query,search]=useState('');
 useEffect(()=>subscribeToDataChanges(()=>bump(v=>v+1)),[]);
 const all=React.useMemo(()=>ticketStock(rows,getTickets(),getCenters()),[rows,rev]);
 const lines=all.filter(l=>!city||l.city===city);
 const countOf=(s:string)=>count(lines.filter(l=>l.status===s));
 const visible=lines.filter(l=>(view==='All requests'||(view==='Needs attention'?l.status!=='In stock':l.status===view))&&
 [l.ticket.ticketId,l.ticket.vehicleNumber,l.ticket.centerName,l.spare,l.city,...l.matches.flatMap(m=>[m.name,m.code])].join(' ').toLowerCase().includes(query.trim().toLowerCase()));
 const order=['Out of stock','All variants at zero','Verify','In stock'];
 visible.sort((a,b)=>order.indexOf(a.status)-order.indexOf(b.status));
 return <details className="rounded-xl border border-slate-200 bg-white text-sm">
 <summary className="cursor-pointer p-4 font-semibold">Open ticket stock check · {city||'All cities'} <span className="ml-3 text-red-700">{countOf(order[0])} out of stock</span> <span className="ml-3 text-orange-800">{countOf(order[1])} with all variants at zero</span> <span className="ml-3 text-amber-800">{countOf(order[2])} to verify</span></summary>
 <div className="px-4 pb-4 space-y-3">
 <p>Checks open tickets with a spare listed and tickets pending spares. Incoming stock is shown separately. Counts are per ticket in each group. No stock is reserved.</p>
 {city&&all.some(l=>l.city==='City unverified')&&<p>Choose All cities to review tickets without a confirmed city.</p>}
 <div className="flex flex-wrap gap-2"><select className="border rounded-lg p-2" aria-label="Ticket stock status" value={view} onChange={e=>change(e.target.value)}>{['Needs attention',...order,'All requests'].map(v=><option key={v}>{v}</option>)}</select>
 <input className="border rounded-lg p-2 min-w-60" placeholder="Ticket, vehicle, centre or spare" value={query} onChange={e=>search(e.target.value)}/></div>
 {!visible.length?<p>{lines.length?'No tickets match this filter.':'No open spare requests loaded for this selection.'}</p>:
 <div className="overflow-auto max-h-96"><table className="text-left w-full"><thead className="sticky top-0 bg-slate-100"><tr>{['Ticket / Vehicle','City / Centre','Required spare','Stock check','Matching stock · On hand / Incoming'].map(h=><th key={h} className="p-2">{h}</th>)}</tr></thead>
 <tbody>{visible.map(({ticket:t,city:c,spare,status,matches,reason},i)=><tr className="border-t align-top" key={i}>
 <td className="p-2 font-medium">{t.ticketId}<br/>{t.vehicleNumber}</td>
 <td className="p-2">{c==='City unverified'?t.location||c:c}<br/>{t.centerName}</td><td className="p-2">{spare}</td>
 <td className="p-2"><b className={status===order[0]?'text-red-700':status==='In stock'?'text-emerald-700':'text-amber-800'}>{status}</b><br/>{reason}</td>
 <td className="p-2">{!matches.length?'No confirmed match':matches.map(r=><div key={r.code}>{r.name} · {r.code} · <b>{r.hand??'—'} / {r.incoming??'—'}</b> {r.issue}</div>)}</td>
 </tr>)}</tbody></table></div>}
 </div></details>
}
