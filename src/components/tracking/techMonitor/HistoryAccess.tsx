import React,{useState,useEffect} from 'react';
import {supabase} from '../../../lib/supabase';
import type {Reading} from './ShiftPanel';

export function useHistoryAccess(){
 const [user,setUser]=useState('');
 const [email,setEmail]=useState('');
 const [notice,setNotice]=useState('');
 const [sending,setSending]=useState(false);
 const [allowed,setAllowed]=useState(false);
 const [saved,setSaved]=useState<Reading[]>([]);
 useEffect(()=>{
  if(!supabase)return;
  const {data}=supabase.auth.onAuthStateChange((event,session)=>{
   if(!session || event==='SIGNED_OUT'){
    setSaved([]);setAllowed(false);setNotice('');
   }
   setUser(session?.user.id??'');
  });
  return ()=>data.subscription.unsubscribe();
 },[]);
 useEffect(()=>{
  const db=supabase;
  if(!db||!user)return;
  let stopped=false,timer:number;
  const load=async()=>{
   try{
    const {data,error}=await db.rpc('fleet_history_read',{p_employee:null});
    if(stopped)return;
    if(error||!Array.isArray(data)){
     setSaved([]);setAllowed(false);
     setNotice(error?.code==='42501'?'This account does not have history access.':'Unable to refresh history. Retrying…');
    }else{
     setAllowed(true);setSaved(data);setNotice('');
    }
   }catch{if(!stopped){setSaved([]);setAllowed(false);setNotice('History unavailable. Retrying…');}}
   if(!stopped)timer=window.setTimeout(load,15000);
  };
  void load();
  return ()=>{stopped=true;clearTimeout(timer);};
 },[user]);
 const access=<section className="rounded-xl border border-slate-200 bg-white p-4 space-y-2">
  <div className="flex flex-wrap justify-between gap-2"><h2 className="font-semibold">24-hour history</h2>
   {user && <button className="text-sm underline" onClick={()=>{setUser('');setSaved([]);setAllowed(false);void supabase?.auth.signOut({scope:'local'});}}>Sign out</button>}
  </div>
  <p className="text-sm text-slate-600">Only shifts with Optional 24-hour history enabled in Android 1.0.8 or later appear here. Each reading expires after 24 hours.</p>
  {!user && <form className="flex gap-2 flex-wrap" onSubmit={async e=>{
   e.preventDefault();if(!supabase||sending)return;
   setSending(true);
   try{
    const {error}=await supabase.auth.signInWithOtp({email:email.trim(),options:{emailRedirectTo:window.location.origin+'/'}});
    setNotice(error?'Could not send a link. Check the email or try again later.':'Open the email link in this browser, then return to Technician Tracking.');
   }catch{setNotice('Email sign-in is unavailable.');}finally{setSending(false);}
  }}>
   <input type="email" value={email} onChange={e=>setEmail(e.target.value)} className="border rounded-lg text-sm px-3 py-2 grow" required placeholder="Authorized manager email" aria-label="Authorized manager email"/>
   <button disabled={sending} className="bg-slate-900 rounded-lg text-sm text-white px-4 py-2">{sending?'Sending…':'Email sign-in link'}</button>
  </form>}
  {notice && <p role="status" className="text-sm text-amber-800">{notice}</p>}
  {allowed && <p className="text-sm text-emerald-800">Manager access · {saved.length} technicians with saved updates</p>}
 </section>;
 return {access,allowed,saved};
}
