import {haversineM, GEOFENCE_RADIUS_M, type HistoryPoint} from './monitorUtils';
import type {Reading} from './ShiftPanel';

export function warnings(r: Reading, now=Date.now()) {
  const alerts:string[]=[];
  if(r.battery!=null && r.battery<20 && !r.charging) alerts.push(r.battery<10?'Critical battery':'Low battery');
  if(r.health?.gps===false) alerts.push('Location disabled');
  if(r.health?.saver===true) alerts.push('Battery saver');
  if(now-Date.parse(r.seen_at)>60000) alerts.push('Phone update delayed');
  if(!r.fix_at) alerts.push('Waiting for GPS');
  else if(now-Date.parse(r.fix_at)>120000) alerts.push('GPS delayed');
  return alerts;
}

type Centre={name:string;latitude:number;longitude:number};
export function activity(points:HistoryPoint[], centers:Centre[]) {
  const events:{time:string;text:string}[]=[];
  let inside='', entered=0, moving=0, stationary=0, dwell=0, still=0;
  let prev:HistoryPoint|undefined;
  for(const p of points) {
    const time=Date.parse(p.recorded_at);
    const dt=prev?time-Date.parse(prev.recorded_at):0;
    if(dt>180000) {
      events.push({time:p.recorded_at,text:'GPS gap · visit continuity unknown'});
      inside=''; still=0; prev=undefined;
    }
    let nearest='', best=GEOFENCE_RADIUS_M;
    for(const c of centers) {
      const d=haversineM(p.lat,p.lng,c.latitude,c.longitude);
      if(c.name===inside && d<=130) { nearest=inside; break; }
      if(d<=best){best=d;nearest=c.name;}
    }
    if(prev && dt>0) {
      if(inside && inside===nearest) dwell+=dt;
      else if(!nearest && !inside) {
        const moved=haversineM(p.lat,p.lng,prev.lat,prev.lng)>Math.max(50,(prev.accuracy??0)+(p.accuracy??0));
        if(moved){moving+=dt;still=0;} else {stationary+=dt;still+=dt;}
      }
    }
    if(nearest!==inside) {
      if(inside) events.push({time:p.recorded_at,text:'Exited '+inside+' · ~'+Math.round((time-entered)/60000)+' min'});
      if(nearest) events.push({time:p.recorded_at,text:'Observed at '+nearest});
      inside=nearest; entered=time; still=0;
    }
    prev=p;
  }
  return {events,moving,stationary,dwell,still,inside,entered};
}
