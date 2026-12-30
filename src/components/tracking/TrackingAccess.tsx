import {ShiftTotals} from '../../ShiftTotals';
import React,{useEffect,useState} from 'react';
import {supabase} from '../../lib/supabase';
import type {Session} from '@supabase/supabase-js';

export function useTrackingSession(){
  const [session,setSession]=useState<Session|null|undefined>(supabase?undefined:null);
  useEffect(()=>{
    const sub=supabase?.auth.onAuthStateChange((_,next)=>setSession(next));
    return ()=>sub?.data.subscription.unsubscribe();
  },[]);
  return session;
}

export function TrackingAccess({session,children}:{session:Session|null|undefined;children:React.ReactNode}){
  const [email,setEmail]=useState('');
  const [message,setMessage]=useState('');
  const [busy,setBusy]=useState(false);
  const [status,setStatus]=useState<'checking'|'allowed'|'denied'|'error'>('checking');
  const [retry,setRetry]=useState(0);
  useEffect(()=>{
    const client=supabase;
    if(!client||!session)return;
    let stopped=false;
    const abort=new AbortController();
    const timer=setTimeout(()=>abort.abort(),15000);
    setStatus('checking');
    async function check(){
      try{
        const {error}=await client!.rpc('fleet_history7_read',{}).abortSignal(abort.signal);
        if(!stopped)setStatus(!error?'allowed':error.code==='42501'?'denied':'error');
      }catch{if(!stopped)setStatus('error');}
      finally{clearTimeout(timer);}
    }
    void check();
    return ()=>{stopped=true;clearTimeout(timer);abort.abort();};
  },[session?.user.id,retry]);
  if(!supabase)return <p>Tracking database is unavailable.</p>;
  if(session===undefined||session&&status==='checking')return <p role="status">Checking staff access…</p>;
  if(!session)return <><ShiftTotals embedded/><details className="mt-5 rounded-xl border bg-white p-4 space-y-3"><summary className="cursor-pointer font-medium">Staff access for individual readings</summary>
    <p className="text-sm text-slate-600">Use your authorized staff email for GPS, battery and shift history. Open the email link in this browser. No shift code is required.</p>
    <form className="flex flex-wrap gap-2" onSubmit={async e=>{
      e.preventDefault();if(!supabase||busy)return;
      setBusy(true);setMessage('');
      try{
        const {error}=await supabase.auth.signInWithOtp({email:email.trim(),options:{shouldCreateUser:false,emailRedirectTo:window.location.origin+'/'}});
        setMessage(error?error.message:'Check your inbox. Open the link in this browser and return to this tab.');
      }catch{setMessage('Could not request a sign-in link. Try again.');}finally{setBusy(false);}
    }}>
      <input type="email" autoComplete="email" required value={email} onChange={e=>setEmail(e.target.value)} aria-label="Staff email" placeholder="Staff email" className="grow rounded-lg border p-2 text-sm"/>
      <button disabled={busy} className="rounded-lg bg-blue-700 text-white py-2 px-4 text-sm">{busy?'Requesting…':'Email sign-in link'}</button>
    </form>
    <p role="status" className="text-sm">{message}</p>
    <a className="text-blue-700 underline text-sm" href="/#/operations" target="_blank" rel="noreferrer">View public operations totals</a>
  </details></>;
  return <>
    <div className="mb-4 flex flex-wrap items-center gap-3 bg-white border rounded-xl p-3 text-sm">
      <span className="grow">{status==='allowed'?'Staff access verified · '+session.user.email:status==='denied'?'This account does not have tracking access. Sign out and use your authorized staff email.':'Unable to verify staff access.'}</span>
      {status==='error'&&<button className="underline" onClick={()=>setRetry(n=>n+1)}>Retry</button>}
      <button className="underline" onClick={()=>void supabase?.auth.signOut({scope:'local'})}>Sign out</button>
    </div>
    {status==='allowed'?children:<ShiftTotals embedded/>}
  </>;
}
