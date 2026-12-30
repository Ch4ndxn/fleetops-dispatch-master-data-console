import {classifyFreshness,type Freshness,normEid} from './monitorUtils';

type Signal={employee_id:string;seen_at:string;active_seconds?:number|null};
export function phoneActivity(roster:Signal[],readings:Signal[],now=Date.now()){
 const byId=new Map<string,Signal>();
 for(const row of [...roster,...readings]){
  const eid=normEid(row.employee_id),ms=Date.parse(row.seen_at);
  if(!eid||!Number.isFinite(ms)||now-ms>=300000)continue;
  const prev=byId.get(eid);
  if(!prev||ms>Date.parse(prev.seen_at))byId.set(eid,{...row,active_seconds:row.active_seconds??prev?.active_seconds});
 }
 return byId;
}
export function phoneStatus(seen:string|undefined,gps:string|undefined,now=Date.now()):Freshness{
 const newest=Math.max(Date.parse(seen||'')||0,Date.parse(gps||'')||0);
 if(!newest)return 'none';
 const age=now-newest;
 if(age<300000)return Math.round(age/1000)<=45?'live':'delayed';
 return age===300000?'stale':classifyFreshness(new Date(newest).toISOString(),now);
}
