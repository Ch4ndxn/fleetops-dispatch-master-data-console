import {GEOFENCE_RADIUS_M,haversineM} from './monitorUtils';

type Site={name:string;latitude:number;longitude:number;active?:boolean};
type Mode='Traveling'|'Idle'|'In DC';
export interface Fix {lat:number;lng:number;accuracy?:number|null;recorded_at:string;segment?:number}
export interface ActivitySplit {
  lastFixMs:number; kind:Mode|null; lastCenterName:string|null;
  travelingSeconds:number; idleSeconds:number; atCenterSeconds:number;
}
type Cursor=ActivitySplit & {anchor:Fix|null;previous:Fix|null;pending:number};
const freshMs=120000;
export function activityNow(s?:ActivitySplit|null,now=Date.now()){
  return s && now-s.lastFixMs<=freshMs && now>=s.lastFixMs-30000 ? s.kind : null;
}
function empty():Cursor {
  return {lastFixMs:0,kind:null,lastCenterName:null,travelingSeconds:0,idleSeconds:0,atCenterSeconds:0,anchor:null,previous:null,pending:0};
}
function advance(state:Cursor,f:Fix,sites:Site[]){
  const ms=Date.parse(f.recorded_at);
  if(!Number.isFinite(ms)||ms<=state.lastFixMs)return;
  const previous=state.previous;
  const gap=ms-state.lastFixMs;
  const connected=previous && gap<=freshMs && previous.segment===f.segment;
  const seconds=connected?gap/1000:0;
  const last=state.kind;
  state.lastFixMs=ms;
  state.lastCenterName=null;
  state.kind=null;
  state.previous=null;
  const ok=Number.isFinite(f.lat)&&Number.isFinite(f.lng)&&Math.abs(f.lat)<=90&&Math.abs(f.lng)<=180&&
    !(f.lat===0&&f.lng===0)&&(f.accuracy==null||f.accuracy>=0&&f.accuracy<=50);
  if(!ok){state.anchor=null;state.pending=0;return;}
  let nearest=Infinity;
  for(const c of sites){
    if(c.active===false||!c.latitude||!c.longitude)continue;
    const d=haversineM(f.lat,f.lng,c.latitude,c.longitude);
    if(d<nearest){nearest=d;if(d<=GEOFENCE_RADIUS_M)state.lastCenterName=c.name;}
  }
  if(!Number.isFinite(nearest)){state.anchor=null;state.pending=0;return;}
  state.previous=f;
  if(connected && last==='In DC')state.atCenterSeconds+=seconds;
  if(nearest<=GEOFENCE_RADIUS_M){
    if(connected && last==='Traveling')state.travelingSeconds+=seconds;
    if(connected && last==='Idle')state.idleSeconds+=seconds;
    state.kind='In DC';state.anchor=null;state.pending=0;return;
  }
  if(!connected||!state.anchor){state.anchor=f;state.pending=0;return;}
  const a=state.anchor;
  const distance=haversineM(a.lat,a.lng,f.lat,f.lng);
  const threshold=Math.max(15,(a.accuracy??10)+(f.accuracy??10));
  if(distance>threshold){
    state.kind='Traveling';state.travelingSeconds+=state.pending+seconds;
    state.anchor=f;state.pending=0;
  }else if(last==='Idle'||ms-Date.parse(a.recorded_at)>=30000){
    state.kind='Idle';state.idleSeconds+=state.pending+seconds;state.pending=0;
    if(ms-Date.parse(a.recorded_at)>=120000)state.anchor=f;
  }else{
    state.pending+=seconds;
    if(last==='Traveling')state.kind='Traveling';
  }
}

export function summarizeActivity(points:Fix[],sites:Site[]):ActivitySplit{
  const s=empty();
  for(const f of points)advance(s,f,sites);
  return s;
}
// Keep coordinates in memory only. Never mix sessions across days or accounts.
const live=new Map<string,Cursor>();
export function resetActivity(){live.clear();}
export function recordFix(key:string,fix:Fix,sites:Site[]){
  if(!sites.length)return null;
  let s=live.get(key);
  if(!s){s=empty();live.set(key,s);}
  advance(s,fix,sites);
  return s;
}
export function currentSplit(key:string):ActivitySplit|null{return live.get(key)??null;}
