import React from 'react';
import {activity,warnings} from './shiftStats';
import {summariseRoute,formatDistance} from './monitorUtils';
import {TechMap} from './TechMap';
import type {Reading} from './ShiftPanel';
import type {Center} from '../../../types';

export function ShiftActivity({reading:r,centers}:{reading:Reading;centers:Center[]}) {
  const points=r.trail??[];
  const stats=activity(points,centers);
  const route=summariseRoute(points);
  const minutes=(ms:number)=>Math.max(0,Math.round(ms/60000))+' min';
  const alerts=warnings(r);
  const last=Date.parse(route.last??'');
  if(Date.now()-last<180000){
    if(stats.still>=1800000) alerts.push('Stationary outside a centre for 30+ minutes');
    if(stats.inside && last-stats.entered>=7200000) alerts.push('At '+stats.inside+' for 2+ hours');
  }
  return <section className="rounded-xl border bg-white p-4 space-y-3 text-sm">
    <h3 className="font-bold">Current shift · {minutes(Date.now()-Date.parse(r.started!))}</h3>
    {!!alerts.length && <p className="text-amber-800">{alerts.join(' · ')}</p>}
    {!points.length ? <p>Waiting for a route sample with accuracy within 50 m.</p> : <>
      <p>{formatDistance(route.distanceM)} recorded · {minutes(stats.moving)} moving outside centres · {minutes(stats.stationary)} stationary outside · {minutes(stats.dwell)} at centres</p>
      <TechMap segments={route.segments} focusToken={points.length} marker={points.length===1?{lat:points[0].lat,lng:points[0].lng,color:"#0f766e",label:"First sample"}:null} height={220}/>
      <p className="text-xs text-slate-500">Estimates from up to 720 samples. Time gaps over 3 minutes and crossing intervals are excluded from duration totals. Presence does not confirm a repair.</p>
      <ol className="max-h-44 overflow-auto">{stats.events.reverse().map((e,i)=><li key={i}>{new Date(e.time).toLocaleTimeString()} · {e.text}</li>)}</ol>
    </>}
  </section>;
}
