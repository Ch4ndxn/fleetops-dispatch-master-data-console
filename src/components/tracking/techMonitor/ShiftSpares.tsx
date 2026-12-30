import React,{useEffect,useState} from 'react';
import {ticketStock} from '../../inventory/TicketStock';
import {sheetFeed} from '../../inventory/sheetFeed';
import {getCenters} from '../../../services/storage';
import type {Ticket} from '../../../types';

export function ShiftSpares({tickets}:{tickets:Ticket[]}) {
  const [revision,reload]=useState(0);
  const [rows,setRows]=useState<Parameters<typeof ticketStock>[0]>([]);
  const [notice,setNotice]=useState('Checking vendor inventory…');
  useEffect(()=>{
    let cancelled=false,timer=0;
    async function refresh(){
      try{
        const id=localStorage.getItem('fleet.vendorSheet');
        const result=id?await sheetFeed(id):null;
        if(cancelled)return;
        setRows(result?.rows??[]);
        setNotice(result?'Vendor sheet checked at '+new Date().toLocaleTimeString():'No vendor sheet connected in this browser. Only ticket demand is shown.');
      }catch{
        if(!cancelled){setRows([]);setNotice('Vendor stock unavailable. Verify quantities before dispatch.');}
      }finally{
        if(!cancelled)timer=window.setTimeout(refresh,120000);
      }
    }
    void refresh();
    return ()=>{cancelled=true;window.clearTimeout(timer);};
  },[revision]);
  const lines=ticketStock(rows,tickets,getCenters());
  return <section className="bg-white p-4 rounded-xl border space-y-2">
    <h3 className="font-bold">Spare demand · open cases</h3>
    <p className="text-xs">{notice} City stock excludes technician issue and consumption records.</p>
    <details className="text-xs"><summary className="cursor-pointer">Vendor sheet connection</summary>
      <form className="flex flex-wrap gap-2 my-2" onSubmit={e=>{
        e.preventDefault();
        const raw=String(new FormData(e.currentTarget).get('sheet')).trim();
        const id=raw.match(/spreadsheets\/d\/([a-zA-Z0-9_-]+)/)?.[1]??raw;
        if(id && !/^[a-zA-Z0-9_-]{20,120}$/.test(id)){setNotice('Enter a Google Sheets URL or ID.');return;}
        try{
          if(id)localStorage.setItem('fleet.vendorSheet',id);
          else localStorage.removeItem('fleet.vendorSheet');
          setRows([]);setNotice('Checking vendor inventory…');reload(v=>v+1);
        }catch{setNotice('Browser storage unavailable.');}
      }}>
        <input className="border rounded p-2 grow" name="sheet" aria-label="Vendor sheet URL or ID" placeholder="Vendor sheet URL or ID · blank to disconnect"/>
        <button className="bg-slate-900 text-white rounded px-3">Save for this browser</button>
      </form>
    </details>
    {!lines.length && <p>No spare requests recorded.</p>}
    {lines.map(({ticket:t,spare,status,reason,city,matches})=>
      <div key={t.id+'-'+spare} className="border-t py-2 text-sm">
        {t.ticketId} · {t.centerName} · {t.vehicleNumber} · <strong>{spare}</strong> · {t.status}
        {!!rows.length && <p className={status==='In stock'?'text-emerald-700':status==='Verify'?'text-amber-800':'text-red-700'}>
          {city} · {status} {reason} {matches.map(m=>m.code+' ('+(m.hand??'—')+' on hand, '+(m.incoming??'—')+' incoming)').join(', ')}
        </p>}
      </div>)}
  </section>;
}
