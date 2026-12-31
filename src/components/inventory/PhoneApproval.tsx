import {useState} from 'react';
import {supabase} from '../../lib/supabase';

type Preview={id:string;employee:string;name:string;city:string};
const field='block rounded-lg border border-slate-300 px-3 py-2 font-mono text-sm w-full';
export default function PhoneApproval(){
  const [reference,setReference]=useState('');
  const [secret,setSecret]=useState('');
  const [preview,setPreview]=useState<Preview|null>(null);
  const [busy,setBusy]=useState(false);
  const [message,setMessage]=useState('');
  function reset(){
    setPreview(null);setSecret('');setReference('');setMessage('');
  }
  async function submit(){
    if(busy)return;
    const ref=reference.trim().toUpperCase();
    const code=secret.trim().replace(/-/g,'').toLowerCase();
    if(!/^[0-9A-F]{8}$/.test(ref)||!(/^[0-9a-f]{32}$/.test(code))){
      setMessage('Enter the 8-character phone reference and the full supervisor code.');return;
    }
    setBusy(true);setMessage('');
    try{
      if(!supabase)throw Error();
      const {data,error}=await supabase.rpc('fleet_approve_reference',{ref,secret:code,confirm_id:preview?.id??null});
      if(error||!data)throw Error();
      if(data.error){
        setSecret('');setPreview(null);setMessage('Check your code and the pending reference. Already approved phones can refresh Spare Bag.');return;
      }
      if(preview){
        if(data.approved!==true)throw Error();
        reset();setMessage('Phone '+ref+' approved. Tap Refresh in Spare Bag on the phone.');
      }else{
        if(!data.id||!data.employee)throw Error();
        setPreview(data);
      }
    }catch{
      setPreview(null);setSecret('');
      setMessage('Approval service unavailable. Refresh the phone to check its status before retrying.');
    }finally{setBusy(false)}
  }
  return <details className="rounded-xl border bg-white p-4" onToggle={e=>{if(!e.currentTarget.open&&!busy)reset()}}>
    <summary className="cursor-pointer font-semibold">Approve phone with code</summary>
    <p className="my-3 text-sm">On the technician’s phone, open Spare Bag and tap Request approval for this phone. Keep the supervisor code private.</p>
    <form autoComplete="off" onSubmit={e=>{e.preventDefault();void submit()}} className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-2">
        <label className="text-sm">Phone reference<input required maxLength={8} spellCheck={false} disabled={busy||!!preview} value={reference} onChange={e=>setReference(e.target.value.toUpperCase())} className={field} /></label>
        <label className="text-sm">Supervisor code<input required type="password" autoComplete="off" maxLength={40} disabled={busy||!!preview} value={secret} onChange={e=>setSecret(e.target.value)} className={field} /></label>
      </div>
      {preview&&<p className="rounded-lg bg-amber-50 p-3">Confirm {preview.name} ({preview.employee}) · {preview.city} · {reference}. Check the reference on the phone before approving.</p>}
      <button type="submit" disabled={busy} className="rounded-lg bg-slate-900 px-4 py-2 text-sm text-white disabled:opacity-50">{busy?'Checking…':preview?'Confirm approval':'Check phone'}</button>
      <button type="button" disabled={busy} className="ml-3 text-sm" onClick={reset}>Cancel</button>
      <p role="status" className="text-sm">{message}</p>
    </form>
  </details>
}
