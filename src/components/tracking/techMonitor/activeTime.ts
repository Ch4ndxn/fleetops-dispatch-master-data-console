import { supabase } from "../../../lib/supabase";
import { localDate } from '../../../lib/date';
import {recordFix,currentSplit,resetActivity} from './activity';
export {activityNow,summarizeActivity} from './activity';

const SESSION_GAP_MS = 5 * 60_000; // 5-minute gap resets active session timer & pauses split accumulation

interface ActiveSession {
  firstSeenMs: number;
  lastSeenMs: number;
}


interface CenterPoint {
  name: string;
  latitude: number;
  longitude: number;
}

function storageKey(day = localDate()): string {
  return `fleetops_active_sessions_${day}`;
}


function readJson<T>(key: string): Record<string, T> {
  try {
    const raw = localStorage.getItem(key);
    const parsed: unknown = raw ? JSON.parse(raw) : null;
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, T>) : {};
  } catch {
    return {};
  }
}

function writeJson<T>(key: string, map: Record<string, T>): void {
  try {
    localStorage.setItem(key, JSON.stringify(map));
  } catch {
    // ignore storage quota errors
  }
}

/**
 * Records a phone check-in timestamp and returns the current active session
 * duration in seconds (from first check-in to last check-in; a gap > 5 min resets).
 */
export function trackActiveSeconds(employeeId: string, seenAtIso: string | null | undefined): number | null {
  const eid = employeeId.trim().toUpperCase();
  if (!eid || !seenAtIso) return null;
  const ms = Date.parse(seenAtIso);
  if (!Number.isFinite(ms)) return null;

  const day = localDate(new Date(ms));
  if(day===totalsDay && totals.has(eid)) return totals.get(eid)!.active_s;
  const sessions = readJson<ActiveSession>(storageKey(day));
  const cur = sessions[eid];

  if (!cur) {
    sessions[eid] = { firstSeenMs: ms, lastSeenMs: ms };
    writeJson(storageKey(day), sessions);
    return 0;
  }

  if (ms > cur.lastSeenMs) {
    if (ms - cur.lastSeenMs > SESSION_GAP_MS) {
      sessions[eid] = { firstSeenMs: ms, lastSeenMs: ms };
    } else {
      sessions[eid] = { firstSeenMs: cur.firstSeenMs, lastSeenMs: ms };
    }
    writeJson(storageKey(day), sessions);
  } else if (ms < cur.firstSeenMs && cur.firstSeenMs - ms <= SESSION_GAP_MS) {
    sessions[eid] = { firstSeenMs: ms, lastSeenMs: cur.lastSeenMs };
    writeJson(storageKey(day), sessions);
  }

  const updated = sessions[eid];
  return Math.max(0, Math.floor((updated.lastSeenMs - updated.firstSeenMs) / 1000));
}

export function getTrackedActiveSeconds(employeeId: string, day = localDate()): number | null {
  const eid = employeeId.trim().toUpperCase();
  if (!eid) return null;
  const cur = readJson<ActiveSession>(storageKey(day))[eid];
  if (!cur) return null;
  return Math.max(0, Math.floor((cur.lastSeenMs - cur.firstSeenMs) / 1000));
}

export function trackActivitySplit(employee:string, iso:string|null|undefined,lat:number|null|undefined,lng:number|null|undefined,centers:CenterPoint[],accuracy?:number|null){
  const eid=employee.trim().toUpperCase();
  if(!eid||!iso||lat==null||lng==null)return null;
  const ms=Date.parse(iso);
  if(!Number.isFinite(ms)||ms>Date.now()+30000||ms<Date.now()-120000)return null;
  return recordFix(localDate(new Date(ms))+'|'+eid,{recorded_at:iso,lat,lng,accuracy},centers);
}

export function getActivitySplit(employee:string,day=localDate()){
  return currentSplit(day+'|'+employee.trim().toUpperCase());
}

export function activeTime(seconds?: number | null) {
  if (seconds == null || !Number.isFinite(seconds) || seconds < 0) return '—';
  const n = Math.floor(seconds);
  return [Math.floor(n / 3600), Math.floor(n / 60) % 60, n % 60]
    .map(x => String(x).padStart(2, '0'))
    .join(':');
}

// Server totals survive closed tabs. Keep local estimates for offline deployments.
type DailyTotals = {employee_id:string;center_s:number;travel_s:number;active_s:number};
let totals = new Map<string,DailyTotals>();
let totalsDay = '';
let staffSession = '';
export function hasSharedTotals(){ return totalsDay===localDate() && totals.size>0; }
supabase?.auth.onAuthStateChange((_,session)=>{
  if (staffSession && staffSession!==session?.user.id) {
    resetActivity();totals.clear();
    staffSession='';
    window.location.reload();
  }
});
export async function refreshActivity(signal:AbortSignal) {
  if (!supabase) return;
  const {data:{session}}=await supabase.auth.getSession();
  if (!session || signal.aborted) return;
  staffSession=session.user.id;
  const {data,error}=await supabase.rpc('fleet_today_activity').abortSignal(signal);
  if (signal.aborted || session.user.id!==staffSession) return;
  if(error || !Array.isArray(data)){ totals.clear(); return; }
  totalsDay=localDate();
  totals=new Map((data as DailyTotals[]).map(r=>[r.employee_id,r]));
}
