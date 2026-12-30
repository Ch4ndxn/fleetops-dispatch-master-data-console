import React from 'react';
import {ticketStock} from '../../inventory/TicketStock';
import {useDatabaseStock} from '../../inventory/DatabaseStock';
import {getCenters} from '../../../services/storage';
import type {Ticket} from '../../../types';

export function ShiftSpares({tickets}:{tickets:Ticket[]}) {
  const {rows,access}=useDatabaseStock();
  const lines=ticketStock(rows,tickets,getCenters());
  return <section className="bg-white p-4 rounded-xl border space-y-2">
    <h3 className="font-bold">Spare demand · open cases</h3>
    {access}
    <p className="text-xs">Shared city stock includes confirmed technician consumption.</p>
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
