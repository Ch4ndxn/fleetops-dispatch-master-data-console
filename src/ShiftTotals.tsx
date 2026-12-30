import {useEffect, useState} from 'react';
import {supabase} from './lib/supabase';

type Totals = {online:number; recent:number; gps:number|null; low:number|null; charging:number|null; people:number; shifts:number; updated:string};
const metrics = [
  ['online','Reporting now','Technicians synced in the last 2 minutes'],
  ['recent','Reported · 24 hours','Technicians with a recent reading on an unclosed shift'],
  ['gps','Recent GPS','Reporting with a fix under 5 minutes old'],
  ['low','Low battery','Reporting below 20% charge'],
  ['charging','Charging','Reporting while connected to power'],
  ['people','Technicians · 7 days','Distinct technicians with saved history'],
  ['shifts','Sessions · 7 days','Distinct sessions with saved history']
] as const;

export function ShiftTotals({embedded=false}:{embedded?:boolean}){
  const [stats,setStats]=useState<Totals>();
  const [error,setError]=useState(false);
  useEffect(()=>{
    let closed=false, timer:number;
    async function refresh(){
      try {
        if(!supabase) throw Error();
        const {data,error}=await supabase.rpc('fleet_shift_totals',{}).abortSignal(AbortSignal.timeout(15000));
        if(error || !data) throw Error();
        if(!closed){setStats(data);setError(false)}
      } catch {if(!closed)setError(true)}
      finally {if(!closed)timer=window.setTimeout(refresh,30000)}
    }
    void refresh();
    return ()=>{closed=true;window.clearTimeout(timer)};
  },[]);
  return <section aria-label="Public operations totals" style={embedded?{color:'#142f3e'}:{background:'#eef3f5',color:'#142f3e',minHeight:'100dvh',padding:'clamp(18px,5vw,72px)',overflowY:'auto',height:'100dvh'}}>
    <div style={{maxWidth:1060,margin:'auto'}}>
      <header style={{background:'#10394a',color:'white',padding:'32px',borderRadius:20}}>
        <strong style={{color:'#88e9c1',letterSpacing:2}}>FLEETOPS  /  OPERATIONS</strong>
        <h1 style={{fontSize:'clamp(28px,5vw,48px)',fontWeight:700,margin:'16px 0'}}>Shift overview</h1>
        <p role="status">{error?'Refresh failed · retrying in 30 seconds. ':''}{stats?'Last updated '+new Date(stats.updated).toLocaleString('en-IN',{timeZone:'Asia/Kolkata'})+' IST':error?'':'Loading fleet totals…'}</p>
      </header>
      <section style={{display:'grid',gridTemplateColumns:'repeat(auto-fit,minmax(min(100%,225px),1fr))',gap:16,margin:'20px 0'}}>
        {metrics.map(([key,title,detail])=><article key={key} style={{background:'white',padding:24,borderRadius:16,border:'1px solid #dae5e9'}}>
          <h2 style={{fontWeight:600}}>{title}</h2>
          <div style={{fontSize:42,fontWeight:700,color:key==='low'?'#a74917':'#086a60'}}>{stats?.[key]?.toLocaleString('en-IN')??'—'}</div>
          <p style={{color:'#526572',fontSize:14}}>{stats && stats[key]===null?'Hidden · fewer than 5 readings available':detail}</p>
        </article>)}
      </section>
      <p>Refreshes every 30 seconds. Seven-day totals cover the last 168 hours. GPS and battery counts require at least five reporting technicians with relevant data.</p>
    </div>
  </section>
}
