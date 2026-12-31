import {useEffect, useState} from 'react';
import {supabase as db} from '../lib/supabase';

type Policy = {code:number; minimum_code:number; version:string; sha256:string; notes:string};
type Device = {employee:string; build_code:number; build_name:string; seen_at:string};
const repo='Ch4ndxn/fleetops-dispatch-master-data-console';
const button='rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white disabled:opacity-40';
const input='rounded-lg border border-slate-300 px-3 py-2 text-sm';
const card='space-y-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm';

export default function UpdatesPage(){
  const [admin,setAdmin]=useState(false), [email,setEmail]=useState('');
  const [policy,setPolicy]=useState<Policy|null>(null), [draft,setDraft]=useState<Policy|null>(null);
  const [devices,setDevices]=useState<Device[]>([]), [message,setMessage]=useState('');
  const [missing,setMissing]=useState(false), [busy,setBusy]=useState(false);
  const [filter,setFilter]=useState('');
  async function load(){
    if(!db) {setMissing(true);return}
    const {data,error}=await db.from('fleet_ota_policy').select('*').maybeSingle();
    setMissing(!!error);
    if(error){setAdmin(false);setDevices([]);return}
    setPolicy(data);
    const session=await db.auth.getSession();
    const ok=!!session.data.session && (await db.rpc('fleet_ota_admin')).data===true;
    setAdmin(ok);
    if(!ok){setDevices([]);return}
    const rows=await db.from('fleet_ota_devices').select('employee,build_code,build_name,seen_at').order('seen_at',{ascending:false});
    if(rows.error)setMessage(rows.error.message);
    setDevices(rows.data||[]);
  }
  useEffect(()=>{
    void load();
    const timer=setInterval(()=>void load(),60000);
    const auth=db?.auth.onAuthStateChange(()=>{setAdmin(false);setDevices([]);setTimeout(()=>void load(),0)});
    return ()=>{clearInterval(timer);auth?.data.subscription.unsubscribe()};
  },[]);
  async function action(fn:()=>Promise<void>){
    setBusy(true);setMessage('');
    try{await fn()}catch(e){setMessage((e as Error).message||'Please try again.')}finally{setBusy(false)}
  }
  async function latest(){
    const res=await fetch('https://api.github.com/repos/'+repo+'/releases/latest',{cache:'no-store'});
    if(!res.ok)throw Error('No published technician release found. Check GitHub Releases.');
    const release=await res.json();
    const version=String(release.tag_name).replace(/^technician-v/,'');
    const asset=release.assets.find((a:{name:string})=>a.name==='FleetOps-Technician-'+version+'.apk');
    const code=Number(release.body?.match(/Build code ([0-9]+)/)?.[1]);
    if(!/^\d+\.\d+\.\d+$/.test(version)||!Number.isSafeInteger(code)||code<11||
       !/^sha256:[a-f0-9]{64}$/.test(asset?.digest||'')||release.tag_name!=='technician-v'+version)
       throw Error('Release metadata or APK digest is missing.');
    setDraft({version,code,minimum_code:1,sha256:asset.digest.slice(7),notes:release.name||''});
  }
  async function save(next:Policy|null){
    if(!db||!admin)return;
    if(!window.confirm(next?('Publish '+next.version+'? Builds below '+next.minimum_code+' will be blocked.'):'Pause all update prompts on the next check?'))return;
    const table=db.from('fleet_ota_policy');
    const result=next?await table.upsert({...next,singleton:true}).select().single():await table.delete().eq('singleton',true).select().single();
    if(result.error)throw result.error;
    setDraft(null);await load();setMessage('Update policy saved.');
  }
  const list=devices.filter(d=>d.employee.toLowerCase().includes(filter.toLowerCase()));
  return <div className="space-y-5 p-5 text-slate-800">
    <header><h1 className="text-2xl font-bold">Technician app updates</h1>
      <a className="text-sm text-blue-700 underline" href={'https://github.com/'+repo+'/releases'} target="_blank" rel="noreferrer">GitHub releases ↗</a></header>
    {message&&<p role="status" className="rounded-lg bg-blue-50 p-3">{message}</p>}
    {missing?<section className={card}><h2 className="font-semibold">Cloud controls unavailable</h2>
      <p>Check Supabase connectivity and the OTA migration. Without the policy table, v1.0.10 checks the latest GitHub release. Device reporting needs the migration.</p></section>:
    <section className={card}><h2 className="font-semibold">{policy?'Latest '+policy.version+' · minimum build '+policy.minimum_code:'Rollout paused'}</h2>
      <p>{policy?.notes}</p>
      {!admin?<form className="flex flex-wrap gap-2" onSubmit={e=>{e.preventDefault();void action(async()=>{
        const r=await db!.auth.signInWithOtp({email:email.trim(),options:{emailRedirectTo:location.origin}});
        if(r.error)throw r.error;setMessage('Check your email and reopen App Updates after signing in. Only approved accounts can manage releases.');
      })}}><input aria-label="Admin email" className={input} type="email" required placeholder="Admin email" value={email} onChange={e=>setEmail(e.target.value)}/>
      <button className={button} disabled={busy}>Email sign-in link</button></form>:
      <><div className="flex flex-wrap gap-3">
        <button className={button} disabled={busy} onClick={()=>action(latest)}>Import latest GitHub APK</button>
        {policy&&<><button className={input} onClick={()=>setDraft(policy)}>Edit policy</button><button className={input} disabled={busy} onClick={()=>action(()=>save(null))}>Pause rollout</button></>}
        <button className={input} onClick={()=>db?.auth.signOut()}>Sign out</button></div>
        {draft&&<div className="space-y-3"><p>Version {draft.version} · build {draft.code}</p>
          <label>Minimum build <input className={input} type="number" min={1} max={draft.code} value={draft.minimum_code} onChange={e=>setDraft({...draft,minimum_code:Number(e.target.value)})}/></label>
          <div className="flex gap-2"><button className={input} onClick={()=>setDraft({...draft,minimum_code:1})}>Optional for all</button>
          <button className={input} onClick={()=>setDraft({...draft,minimum_code:draft.code})}>Require latest</button></div>
          <textarea className={input+' block w-full'} aria-label="Release notes" maxLength={600} value={draft.notes} onChange={e=>setDraft({...draft,notes:e.target.value})}/>
          <button className={button} disabled={busy||!Number.isInteger(draft.minimum_code)||draft.minimum_code<1||draft.minimum_code>draft.code} onClick={()=>action(()=>save(draft))}>Publish policy</button></div>}</>}
    </section>}
    {admin&&<section className={card}><h2 className="font-semibold">Reported installations · {devices.length}</h2>
      <p className="text-sm">Self-reported by v1.0.10 or newer. A technician may use multiple devices. Refreshes every minute.</p>
      <input className={input} placeholder="Filter employee ID" aria-label="Employee ID" value={filter} onChange={e=>setFilter(e.target.value)}/>
      <div className="overflow-auto"><table className="w-full text-left text-sm"><thead><tr>{['Employee','Installed','Status','Last report'].map(h=><th key={h} className="py-3">{h}</th>)}</tr></thead>
        <tbody>{list.map((d,i)=><tr className="border-t" key={i}><td className="py-3">{d.employee}</td><td>{d.build_name} ({d.build_code})</td>
          <td>{!policy?'Paused':d.build_code<policy.minimum_code?'Required':d.build_code<policy.code?'Optional':'Current'}</td>
          <td>{new Date(d.seen_at).toLocaleString()}</td></tr>)}</tbody></table></div>
      {!list.length&&<p>No matching reports yet.</p>}</section>}
  </div>
}
