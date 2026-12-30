import { supabase } from "../../../lib/supabase";
import { localDate } from '../../../lib/date';
import { GEOFENCE_RADIUS_M, haversineM } from './monitorUtils';

const SESSION_GAP_MS = 5 * 60_000; // 5-minute gap resets active session timer & pauses split accumulation

interface ActiveSession {
  firstSeenMs: number;
  lastSeenMs: number;
}

export interface ActivitySplit {
  lastFixMs: number;
  lastInCenter: boolean;
  lastCenterName: string | null;
  atCenterSeconds: number;
  travelingSeconds: number;
}

interface CenterPoint {
  name: string;
  latitude: number;
  longitude: number;
}

function storageKey(day = localDate()): string {
  return `fleetops_active_sessions_${day}`;
}

function splitKey(day = localDate()): string {
  return `fleetops_activity_split_${day}`;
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

function findContainingCenter(lat: number, lng: number, centers: CenterPoint[]): string | null {
  let bestName: string | null = null;
  let bestDist = Infinity;
  for (const c of centers) {
    if (!c.latitude || !c.longitude) continue;
    const d = haversineM(lat, lng, c.latitude, c.longitude);
    if (d <= GEOFENCE_RADIUS_M && d < bestDist) {
      bestDist = d;
      bestName = c.name;
    }
  }
  return bestName;
}

/**
 * Tracks cumulative In-Center vs Traveling seconds for a technician on a given day
 * from consecutive GPS fixes (<= 5 min apart so offline gaps are never invented).
 */
export function trackActivitySplit(
  employeeId: string,
  fixAtIso: string | null | undefined,
  lat: number | null | undefined,
  lng: number | null | undefined,
  centers: CenterPoint[],
): ActivitySplit | null {
  const eid = employeeId.trim().toUpperCase();
  if (!eid || !fixAtIso || lat == null || lng == null || !Number.isFinite(lat) || !Number.isFinite(lng)) {
    return null;
  }
  const ms = Date.parse(fixAtIso);
  if (!Number.isFinite(ms)) return null;

  const day = localDate(new Date(ms));
  const daily=dailySplit(eid,day); if(daily) return daily;
  const map = readJson<ActivitySplit>(splitKey(day));
  const cur = map[eid];
  const centerName = findContainingCenter(lat, lng, centers);
  const inCenter = centerName !== null;

  if (!cur) {
    const init: ActivitySplit = {
      lastFixMs: ms,
      lastInCenter: inCenter,
      lastCenterName: centerName,
      atCenterSeconds: 0,
      travelingSeconds: 0,
    };
    map[eid] = init;
    writeJson(splitKey(day), map);
    return init;
  }

  if (ms > cur.lastFixMs) {
    const deltaMs = ms - cur.lastFixMs;
    let atCenterSeconds = cur.atCenterSeconds;
    let travelingSeconds = cur.travelingSeconds;
    if (deltaMs <= SESSION_GAP_MS) {
      const addSec = Math.floor(deltaMs / 1000);
      if (cur.lastInCenter) atCenterSeconds += addSec;
      else travelingSeconds += addSec;
    }
    const next: ActivitySplit = {
      lastFixMs: ms,
      lastInCenter: inCenter,
      lastCenterName: centerName,
      atCenterSeconds,
      travelingSeconds,
    };
    map[eid] = next;
    writeJson(splitKey(day), map);
    return next;
  }

  return cur;
}

export function getActivitySplit(employeeId: string, day = localDate()): ActivitySplit | null {
  const eid = employeeId.trim().toUpperCase();
  if (!eid) return null;
  return dailySplit(eid,day) ?? readJson<ActivitySplit>(splitKey(day))[eid] ?? null;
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
    totals.clear();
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
function dailySplit(eid:string, day:string):ActivitySplit|null {
  const r=day===totalsDay && totals.get(eid);
  return r ? {atCenterSeconds:r.center_s,travelingSeconds:r.travel_s,lastFixMs:0,lastInCenter:false,lastCenterName:null}:null;
}
