import {phoneStatus} from './phoneActivity';
import {batteryText, type Reading} from './ShiftPanel';
import {activeTime, getActivitySplit, activityNow, summarizeActivity} from './activeTime';
import React, { useEffect, useMemo, useState, useCallback } from 'react';
import { ArrowLeft, Phone, Navigation, Crosshair, History, ExternalLink } from 'lucide-react';
import { supabase } from '../../../lib/supabase';
import { getAttendance, getCenters, getTickets } from '../../../services/storage';
import { localDate } from '../../../lib/date';
import { Technician, Ticket } from '../../../types';
import { TechMap } from './TechMap';
import { LatestLocation } from './useLatestLocations';
import { ScorecardTab } from './ScorecardTab';
import {
  FRESHNESS_STYLE, GEOFENCE_RADIUS_M, HistoryPoint, classifyFreshness, normEid, describeFreshness,
  formatAgo, formatDateTime, formatDistance, haversineM, summariseRoute,
} from './monitorUtils';

export type DashTab =
  | 'Overview' | 'Live Location' | 'Route History' | 'Visit Logs' | 'Attendance'
  | 'Assigned Cases' | 'Completed Jobs' | 'Spare Bag' | 'Device Health' | 'Performance' | 'Scorecard';

const TABS: DashTab[] = [
  'Overview', 'Live Location', 'Route History', 'Visit Logs', 'Attendance',
  'Assigned Cases', 'Completed Jobs', 'Spare Bag', 'Device Health', 'Performance', 'Scorecard',
];

const DONE = new Set(['Resolved', 'Closed']);
const UNAVAILABLE = 'Data Unavailable';

interface VisitRow {
  id: string; ticket_id: string; center_name: string; action: string;
  lat: number; lng: number; accuracy: number | null; visited_at: string;
}

interface Props {
  historyAllowed?:boolean;
  historyKey?:string;
  phoneSeen?:string;
  activeDuration?:string;
  reading?:Reading;
  tech: Technician;
  /** Every internal id that maps to this employee (duplicate records are merged). */
  techIds?: string[];
  location: LatestLocation | undefined;
  technicians: Technician[];
  onSelect: (employeeId: string) => void;
  onBack: () => void;
}

const Field: React.FC<{ label: string; value: React.ReactNode; muted?: boolean }> = ({ label, value, muted }) => (
  <div>
    <div className="text-[10px] font-bold uppercase tracking-wider text-slate-400">{label}</div>
    <div className={`text-sm mt-0.5 ${muted ? 'text-slate-400 italic' : 'text-slate-800 font-medium'}`}>{value}</div>
  </div>
);

const Empty: React.FC<{ title: string; hint?: string }> = ({ title, hint }) => (
  <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 px-6 py-10 text-center">
    <div className="text-sm font-semibold text-slate-600">{title}</div>
    {hint && <div className="text-xs text-slate-400 mt-1 max-w-md mx-auto">{hint}</div>}
  </div>
);

export const TechnicianDashboard: React.FC<Props> = ({ tech, techIds, location, historyAllowed, historyKey, phoneSeen, activeDuration, reading, technicians, onSelect, onBack }) => {
  const eid = normEid(tech.employeeId);
  const [tab, setTab] = useState<DashTab>('Overview');
  const [, setTick] = useState(0);
  const [follow, setFollow] = useState(false);
  const [focusToken, setFocusToken] = useState(0);

  useEffect(() => { const t = setInterval(() => setTick(x => x + 1), 15_000); return () => clearInterval(t); }, []);
  useEffect(() => { setTab('Overview'); setFollow(false); }, [eid]);

  // ── Local data ──────────────────────────────────────────────────
  const centers = useMemo(() => getCenters().filter(c => c.latitude && c.longitude), []);
  const tickets = useMemo(() => getTickets().filter(t => !!t.assignedTechnicianId && (techIds ?? [tech.id]).includes(t.assignedTechnicianId)), [tech.id, techIds]);
  const open = tickets.filter(t => !DONE.has(t.status));
  const done = tickets.filter(t => DONE.has(t.status));
  const attendance = useMemo(
    () => getAttendance().filter(a => normEid(a.employeeId) === eid).sort((a, b) => b.date.localeCompare(a.date)),
    [eid],
  );

  // ── Visit logs (Supabase) ──────────────────────────────────────
  const [visits, setVisits] = useState<VisitRow[]>([]);
  const [visitsErr, setVisitsErr] = useState<string | null>(null);
  const [visitsLoading, setVisitsLoading] = useState(true);
  useEffect(() => {
    setVisits([]); setVisitsErr(null); setVisitsLoading(true);
    if (!supabase) { setVisitsLoading(false); return; }
    void supabase.from('visit_logs').select('*').eq('employee_id', eid)
      .order('visited_at', { ascending: false }).limit(300)
      .then(({ data, error }) => {
        if (error) setVisitsErr(error.message); else setVisits((data ?? []) as VisitRow[]);
        setVisitsLoading(false);
      });
  }, [eid]);

  // ── Derived location facts ─────────────────────────────────────
  const phoneStyle=FRESHNESS_STYLE[phoneStatus(phoneSeen,location?.updated_at)];
  const gpsStatus=phoneSeen&&!reading?'Waiting for GPS':reading?'Waiting for a GPS fix':'No GPS available';
  const gpsHelp=phoneSeen&&!reading?'The phone is checking in. Waiting for a recent GPS fix.':reading?'Phone data is available. Check Android Location and precise location permission.':'Unlock 24-hour history above for consenting shifts. Live access expires after five minutes without an update.';
  const freshness = classifyFreshness(location?.updated_at);
  const style = FRESHNESS_STYLE[freshness];
  const nearest = useMemo(() => {
    if (!location) return null;
    let best: { name: string; d: number } | null = null;
    for (const c of centers) {
      const d = haversineM(location.lat, location.lng, c.latitude, c.longitude);
      if (!best || d < best.d) best = { name: c.name, d };
    }
    return best && best.d <= GEOFENCE_RADIUS_M ? best : null;
  }, [location, centers]);
  const currentCentre = nearest
    ? (freshness === 'live' || freshness === 'delayed' ? nearest.name : null)
    : null;
  const lastKnownCentre = nearest && !currentCentre ? nearest.name : null;
  const lastVisited = visits[0]?.center_name || null;

  const today = localDate(new Date());
  const visitsToday = visits.filter(v => localDate(new Date(v.visited_at)) === today);
  const centresToday = new Set(visitsToday.map(v => v.center_name)).size;
  const todayAttendance = attendance.find(a => a.date === today);

  const marker = location ? {
    lat: location.lat, lng: location.lng, color: style.color,
    accuracy: location.accuracy, hollow: freshness !== 'live',
    label: `<b>${tech.name}</b><br/>${describeFreshness(location.updated_at)}`,
  } : null;

  const mapsUrl = location ? `https://www.google.com/maps?q=${location.lat},${location.lng}` : null;

  // ── Route history ──────────────────────────────────────────────
  const sevenDays=historyAllowed && historyKey==='staff7';
  const windowMs=sevenDays?604800000:86400000;
  const [phoneLog,setPhoneLog]=useState<{recorded_at:string;battery:number|null;charging:boolean|null}[]>([]);
  const [from, setFrom] = useState(historyAllowed?localDate(new Date(Date.now()-windowMs)):today);
  const [to, setTo] = useState(today);
  const [startT, setStartT] = useState('00:00');
  const [endT, setEndT] = useState('23:59');
  const [hist, setHist] = useState<HistoryPoint[]>([]);
  const [histState, setHistState] = useState<'idle' | 'loading' | 'ok' | 'missing' | 'error'>('idle');
  const [histMsg, setHistMsg] = useState('');
  const [truncated, setTruncated] = useState(false);
  const HIST_LIMIT = 5000;

  const loadHistory = useCallback(async () => {
    if (!supabase) { setHistState('error'); setHistMsg('Database is not configured.'); return; }
    setPhoneLog([]);setHist([]);setHistState('loading');
    if(!from||!to||!startT||!endT){setHistState('error');setHistMsg('Choose dates and times.');return;}
    const lo = new Date(`${from}T${startT}:00`).toISOString();
    const hi = new Date(`${to}T${endT}:59`).toISOString();
    if(lo>hi){setHistState('error');setHistMsg('Choose a valid date range.');return;}
    if(historyAllowed && historyKey){
      const {data,error}=sevenDays?await supabase.rpc('fleet_history7_read',{p_employee:eid,p_from:lo,p_to:hi}):await supabase.rpc('fleet_history_key_read',{p_key:historyKey,p_employee:eid,p_from:lo,p_to:hi});
      if(error||!Array.isArray(data)){setHist([]);setHistState('error');setHistMsg('Check history access and reload.');return;}
      if(data.length){
        if(sevenDays)setPhoneLog(data);
        setHist(data.filter((r:HistoryPoint)=>r.lat!=null&&r.lng!=null));setTruncated(false);setHistState('ok');setFocusToken(t=>t+1);return;
      }
    }
    const { data, error } = await supabase.from('tech_location_history')
      .select('lat,lng,accuracy,recorded_at').eq('employee_id', eid)
      .gte('recorded_at', lo).lte('recorded_at', hi)
      .order('recorded_at', { ascending: true }).limit(HIST_LIMIT);
    if (error) {
      const missing = /does not exist|relation|schema cache/i.test(error.message);
      setHistState(missing ? 'missing' : 'error'); setHistMsg(error.message); setHist([]);
      return;
    }
    setHist((data ?? []) as HistoryPoint[]);
    setTruncated((data?.length ?? 0) >= HIST_LIMIT);
    setHistState('ok');
    setFocusToken(t => t + 1);
  }, [eid, from, to, startT, endT,historyAllowed,historyKey]);

  useEffect(() => { if (tab === 'Route History') void loadHistory(); /* eslint-disable-next-line */ }, [tab, eid]);
  const minute=Math.floor(Date.now()/60000);
  const activity=useMemo(()=>summarizeActivity(hist.filter(h=>h.segment==null||Date.parse(h.recorded_at)>Date.now()-windowMs),centers),[hist,minute,windowMs,centers]);
  const route = useMemo(() => summariseRoute(hist.filter(h=>h.segment==null || Date.parse(h.recorded_at)>Date.now()-windowMs)), [hist,minute,windowMs]);

  // ── Render ─────────────────────────────────────────────────────
  return (
    <div className="space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-center gap-3">
        <button onClick={onBack} className="flex items-center gap-1 text-sm text-slate-500 hover:text-slate-800">
          <ArrowLeft size={16} /> All technicians
        </button>
        <div className="ml-auto flex items-center gap-2">
          <label className="text-[10px] font-bold uppercase tracking-wider text-slate-400">Switch technician</label>
          <select
            value={eid}
            onChange={e => onSelect(e.target.value)}
            className="border border-slate-300 rounded-lg px-2 py-1.5 text-sm bg-white"
          >
            {technicians.map(t => (
              <option key={t.id} value={normEid(t.employeeId)}>{t.name} ({normEid(t.employeeId)}) · {t.city}</option>
            ))}
          </select>
        </div>
      </div>

      <div className="rounded-2xl border border-slate-200 bg-white p-4 flex flex-wrap items-center gap-4">
        <div className="w-12 h-12 rounded-full bg-slate-800 text-white flex items-center justify-center font-bold">
          {tech.name.split(' ').map(w => w[0]).slice(0, 2).join('').toUpperCase()}
        </div>
        <div className="min-w-0">
          <div className="text-lg font-bold text-slate-900">{tech.name}</div>
          <div className="text-xs text-slate-500">{eid} · {tech.city}{tech.zone ? ` · ${tech.zone}` : ''}{tech.vendor ? ` · ${tech.vendor}` : ''}</div>
        </div>
        <span className={`text-xs font-semibold px-2.5 py-1 rounded-full border ${phoneSeen?phoneStyle.badge:style.badge}`}>
          {phoneSeen?phoneStyle.label+' · Phone update '+formatAgo(phoneSeen):location?describeFreshness(location.updated_at):gpsStatus}
        </span>
        <div className="ml-auto flex flex-wrap gap-2">
          {tech.phone && (
            <a href={`tel:${tech.phone}`} className="flex items-center gap-1 text-xs px-3 py-1.5 rounded-lg bg-emerald-600 text-white hover:bg-emerald-700">
              <Phone size={13} /> Call
            </a>
          )}
          {mapsUrl && (
            <a href={mapsUrl} target="_blank" rel="noopener noreferrer"
               className="flex items-center gap-1 text-xs px-3 py-1.5 rounded-lg border border-slate-300 hover:bg-slate-50">
              <ExternalLink size={13} /> Google Maps
            </a>
          )}
          <button onClick={() => setTab('Visit Logs')} className="text-xs px-3 py-1.5 rounded-lg border border-slate-300 hover:bg-slate-50">Visit logs</button>
          <button onClick={() => setTab('Assigned Cases')} className="text-xs px-3 py-1.5 rounded-lg border border-slate-300 hover:bg-slate-50">Cases</button>
        </div>
      </div>

      {/* Tabs */}
      <div className="flex gap-1 overflow-x-auto border-b border-slate-200">
        {TABS.map(t => (
          <button key={t} onClick={() => setTab(t)}
            className={`px-3 py-2 text-sm whitespace-nowrap border-b-2 -mb-px ${
              tab === t ? 'border-blue-600 text-blue-700 font-semibold' : 'border-transparent text-slate-500 hover:text-slate-800'}`}>
            {t}
          </button>
        ))}
      </div>

      {/* ── Overview ── */}
      {tab === 'Overview' && (
        <div className="grid lg:grid-cols-3 gap-4">
          <div className="rounded-2xl border border-slate-200 bg-white p-4 grid grid-cols-2 gap-4 lg:col-span-2">
            <Field label="Mobile" value={tech.phone || '—'} muted={!tech.phone} />
            <Field label="Assigned manager" value={tech.assignedStm || '—'} muted={!tech.assignedStm} />
            <Field label="City / zone" value={`${tech.city}${tech.zone ? ` / ${tech.zone}` : ''}`} />
            <Field label="Vendor" value={tech.vendor || '—'} muted={!tech.vendor} />
            <Field label="Roster status" value={tech.status} />
            <Field label="Active time" value={activeDuration ?? '—'} />
            <Field label="Today's attendance" value={todayAttendance ? todayAttendance.status : 'Not marked'} muted={!todayAttendance} />
            <Field label="Current centre" value={currentCentre ?? (lastKnownCentre ? `Last known near ${lastKnownCentre}` : '—')} muted={!currentCentre && !lastKnownCentre} />
            <Field label="Last visited centre" value={lastVisited ?? '—'} muted={!lastVisited} />
            <Field label="Last GPS update" value={location ? `${formatDateTime(location.updated_at)} (${formatAgo(location.updated_at)})` : gpsStatus} muted={!location} />
            <Field label="GPS accuracy" value={location?.accuracy != null ? `±${Math.round(location.accuracy)} m` : UNAVAILABLE} muted={location?.accuracy == null} />
            <Field label="Battery" value={phoneSeen&&!reading?'Waiting for phone update':batteryText(reading)} muted={reading?.battery==null} />
            <Field label="Speed" value={UNAVAILABLE} muted />
          </div>
          <div className="rounded-2xl border border-slate-200 bg-white p-4 grid grid-cols-2 gap-4 content-start">
            <Field label="Assigned cases" value={tickets.length} />
            <Field label="Pending cases" value={open.length} />
            <Field label="Completed cases" value={done.length} />
            <Field label="Pending spare cases" value={open.filter(t => t.status === 'Pending Spares').length} />
            <Field label="Centres visited today" value={centresToday} />
            <Field label="Visit events today" value={visitsToday.length} />
            {(() => {
              const split = getActivitySplit(eid, today);
              return (
                <>
                  <Field label="Current activity" value={activityNow(split)??'Waiting for GPS'} />
                  <Field label="Idle · observed" value={activeTime(split?.idleSeconds)} />
                  <Field label="In DC · observed" value={split ? activeTime(split.atCenterSeconds) : '—'} muted={!split} />
                  <Field label="Traveling · observed" value={split ? activeTime(split.travelingSeconds) : '—'} muted={!split} />
                </>
              );
            })()}
            <Field label="Distance travelled today" value="See Route History" muted />
          </div>
          <div className="lg:col-span-3">
            {marker ? <TechMap marker={marker} centers={centers.map(c => ({ lat: c.latitude, lng: c.longitude, name: c.name }))} height={320} />
                    : <Empty title={gpsStatus} hint={gpsHelp} />}
          </div>
        </div>
      )}

      {/* ── Live Location ── */}
      {tab === 'Live Location' && (
        <div className="space-y-3">
          {!location ? <>
            <div className="bg-white border rounded-xl p-4 grid gap-3 sm:grid-cols-2">
              <Field label="Battery / charging" value={phoneSeen&&!reading?'Waiting for phone update':batteryText(reading)} />
              <Field label="Phone update" value={reading?formatDateTime(reading.battery_at||reading.seen_at):phoneSeen?formatDateTime(phoneSeen):'No accessible reading'} />
            </div>
            <Empty title={gpsStatus} hint={gpsHelp} />
          </> : (
            <>
              <div className="rounded-xl border border-slate-200 bg-white p-4 grid sm:grid-cols-3 gap-4">
                <Field label="Status" value={describeFreshness(location.updated_at)} />
                <Field label="Latitude, longitude" value={`${location.lat.toFixed(6)}, ${location.lng.toFixed(6)}`} />
                <Field label="Accuracy" value={location.accuracy != null ? `±${Math.round(location.accuracy)} m` : UNAVAILABLE} muted={location.accuracy == null} />
                <Field label="Last GPS timestamp" value={formatDateTime(location.updated_at)} />
                <Field label="Elapsed" value={formatAgo(location.updated_at)} />
                <Field label="Last known address" value={UNAVAILABLE} muted />
                <Field label="Last visited centre" value={lastVisited ?? '—'} muted={!lastVisited} />
                <Field label="Battery / charging" value={phoneSeen&&!reading?'Waiting for phone update':batteryText(reading)} muted={reading?.battery==null} />
                <Field label="Speed" value={UNAVAILABLE} muted />
              </div>
              <div className="flex flex-wrap gap-2">
                <button onClick={() => setFocusToken(t => t + 1)} className="flex items-center gap-1 text-xs px-3 py-1.5 rounded-lg border border-slate-300 hover:bg-slate-50">
                  <Crosshair size={13} /> Centre map on technician
                </button>
                <button onClick={() => setFollow(f => !f)}
                  className={`flex items-center gap-1 text-xs px-3 py-1.5 rounded-lg border ${follow ? 'bg-blue-600 text-white border-blue-600' : 'border-slate-300 hover:bg-slate-50'}`}>
                  <Navigation size={13} /> {follow ? 'Following…' : 'Follow technician'}
                </button>
                <button onClick={() => setTab('Route History')} className="flex items-center gap-1 text-xs px-3 py-1.5 rounded-lg border border-slate-300 hover:bg-slate-50">
                  <History size={13} /> View route history
                </button>
              </div>
              <TechMap marker={marker} follow={follow} focusToken={focusToken}
                centers={centers.map(c => ({ lat: c.latitude, lng: c.longitude, name: c.name }))} height={420} />
              {freshness !== 'live' && (
                <p className="text-xs text-slate-500">
                  This is the <b>last known</b> location, not a live position — the technician has not reported since {formatDateTime(location.updated_at)}.
                </p>
              )}
            </>
          )}
        </div>
      )}

      {/* ── Route History ── */}
      {tab === 'Route History' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-200 bg-white p-3">
            {[['From', from, setFrom, 'date'], ['To', to, setTo, 'date'], ['Start', startT, setStartT, 'time'], ['End', endT, setEndT, 'time']].map(([l, v, set, type]) => (
              <label key={l as string} className="text-[10px] font-bold uppercase tracking-wider text-slate-400">
                {l as string}
                <input type={type as string} value={v as string} onChange={e => (set as (s: string) => void)(e.target.value)}
                  className="block mt-1 border border-slate-300 rounded-lg px-2 py-1 text-sm text-slate-800 normal-case font-normal" />
              </label>
            ))}
            <button onClick={() => void loadHistory()} className="text-xs px-3 py-2 rounded-lg bg-blue-600 text-white hover:bg-blue-700">Load route</button>
          </div>

          <p className="text-xs text-slate-600">{sevenDays?'Last 7 days · Android route and phone history, sampled by minute. Web routes appear if no Android records match.':historyAllowed?'Shows opted-in Android fixes from the past 24 hours. If none are available, web tracker records are shown.':'Unlock history above for opted-in Android history. Only web tracker records are shown here.'}</p>
          {sevenDays && phoneLog.length>0 && <details className="rounded-lg border p-3">
            <summary className="cursor-pointer text-sm font-semibold">Battery and charging history · last 7 days</summary>
            <div className="max-h-64 overflow-auto mt-2 text-sm">
            {phoneLog.filter(r=>Date.parse(r.recorded_at)>Date.now()-windowMs).reverse().map((r,i)=>
              <div key={i} className="flex justify-between gap-2 py-1 border-b">
                <time>{formatDateTime(r.recorded_at)}</time><span>{r.battery==null?'—':r.battery+'%'} {r.charging==null?'':r.charging?'· Charging':'· On battery'}</span>
              </div>)}
            </div>
          </details>}
          {histState === 'loading' && <Empty title="Loading recorded route…" />}
          {histState === 'missing' && (
            <Empty title="Route history is not enabled yet"
              hint="Run supabase/phase1_technician_monitoring.sql in the Supabase SQL Editor to start recording location history. Nothing is shown until real fixes have been recorded." />
          )}
          {histState === 'error' && <Empty title="Could not load route history" hint={histMsg} />}
          {histState === 'ok' && route.points === 0 && (
            <Empty title="No recorded location data for this period" hint="Android history starts when a technician enables it during a shift." />
          )}
          {histState === 'ok' && route.points > 0 && (
            <>
              <div className="rounded-xl border border-slate-200 bg-white p-4 grid grid-cols-2 sm:grid-cols-5 gap-4">
                <Field label="Traveling" value={activeTime(activity.travelingSeconds)} />
                <Field label="Idle" value={activeTime(activity.idleSeconds)} />
                <Field label="In DC" value={activeTime(activity.atCenterSeconds)} />
                <Field label="Recorded fixes" value={route.points} />
                <Field label="Recorded distance" value={formatDistance(route.distanceM)} />
                <Field label="First fix" value={formatDateTime(route.first)} />
                <Field label="Last fix" value={formatDateTime(route.last)} />
                <Field label="GPS data gaps" value={route.gaps.length} />
              </div>
              {truncated && <p className="text-xs text-amber-600">Showing the first {HIST_LIMIT} fixes — narrow the time range to see the rest.</p>}
              <TechMap segments={route.segments} focusToken={focusToken} height={420} />
              <p className="text-[11px] text-slate-400">
                Lines connect only consecutive fixes less than 10 minutes apart. Larger gaps are left blank, not interpolated.
              </p>
              {route.gaps.length > 0 && (
                <div className="rounded-xl border border-slate-200 bg-white overflow-hidden">
                  <div className="px-4 py-2 text-xs font-bold text-slate-500 bg-slate-50">GPS data gaps</div>
                  <table className="w-full text-sm"><tbody>
                    {route.gaps.map((g, i) => (
                      <tr key={i} className="border-t border-slate-100">
                        <td className="px-4 py-1.5">{formatDateTime(g.from)} → {formatDateTime(g.to)}</td>
                        <td className="px-4 py-1.5 text-right text-slate-500">{Math.round(g.ms / 60000)} min without data</td>
                      </tr>
                    ))}
                  </tbody></table>
                </div>
              )}
            </>
          )}
        </div>
      )}

      {/* ── Visit Logs ── */}
      {tab === 'Visit Logs' && (
        visitsLoading ? <Empty title="Loading visit logs…" /> :
        visitsErr ? <Empty title="Could not load visit logs" hint={visitsErr} /> :
        visits.length === 0 ? <Empty title="No visit events recorded" hint="Arrived / completed events appear here when the technician marks them from the tracker." /> : (
          <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[560px]">
            <table className="w-full text-sm">
              <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500">
                <tr><th className="text-left px-4 py-2">Time</th><th className="text-left px-4 py-2">Centre</th><th className="text-left px-4 py-2">Ticket</th><th className="text-left px-4 py-2">Event</th><th className="text-left px-4 py-2">GPS</th></tr>
              </thead>
              <tbody>
                {visits.map(v => (
                  <tr key={v.id} className="border-t border-slate-100">
                    <td className="px-4 py-1.5 whitespace-nowrap">{formatDateTime(v.visited_at)}</td>
                    <td className="px-4 py-1.5">{v.center_name || '—'}</td>
                    <td className="px-4 py-1.5 font-mono text-xs">{v.ticket_id}</td>
                    <td className="px-4 py-1.5">
                      <span className={`text-xs px-2 py-0.5 rounded-full ${v.action === 'completed' ? 'bg-emerald-100 text-emerald-700' : 'bg-blue-100 text-blue-700'}`}>{v.action}</span>
                    </td>
                    <td className="px-4 py-1.5 text-xs text-slate-500">{v.accuracy != null ? `±${Math.round(v.accuracy)} m` : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      )}

      {/* ── Attendance ── */}
      {tab === 'Attendance' && (
        attendance.length === 0 ? <Empty title="No attendance records" /> : (
          <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[560px]">
            <table className="w-full text-sm">
              <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500">
                <tr><th className="text-left px-4 py-2">Date</th><th className="text-left px-4 py-2">Status</th><th className="text-left px-4 py-2">Check-in</th><th className="text-left px-4 py-2">Check-out</th><th className="text-left px-4 py-2">Notes</th></tr>
              </thead>
              <tbody>
                {attendance.slice(0, 120).map(a => (
                  <tr key={a.id} className="border-t border-slate-100">
                    <td className="px-4 py-1.5">{a.date}</td><td className="px-4 py-1.5">{a.status}</td>
                    <td className="px-4 py-1.5">{a.checkInTime ?? '—'}</td><td className="px-4 py-1.5">{a.checkOutTime ?? '—'}</td>
                    <td className="px-4 py-1.5 text-xs text-slate-500">{a.notes ?? ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      )}

      {/* ── Assigned Cases / Completed Jobs ── */}
      {(tab === 'Assigned Cases' || tab === 'Completed Jobs') && (() => {
        const rows: Ticket[] = tab === 'Assigned Cases' ? open : done;
        return rows.length === 0 ? (
          <Empty title={tab === 'Assigned Cases' ? 'No open cases assigned' : 'No completed jobs'} />
        ) : (
          <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[560px]">
            <table className="w-full text-sm">
              <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500">
                <tr><th className="text-left px-4 py-2">Ticket</th><th className="text-left px-4 py-2">Vehicle</th><th className="text-left px-4 py-2">Centre</th><th className="text-left px-4 py-2">Issue</th><th className="text-left px-4 py-2">Priority</th><th className="text-left px-4 py-2">Status</th></tr>
              </thead>
              <tbody>
                {rows.map(t => {
                  const c = centers.find(x => x.name.toLowerCase() === t.centerName.toLowerCase() || x.name.toLowerCase() === `${t.centerName.toLowerCase()}_d`);
                  const dist = location && c ? formatDistance(haversineM(location.lat, location.lng, c.latitude, c.longitude)) : null;
                  return (
                    <tr key={t.id} className="border-t border-slate-100">
                      <td className="px-4 py-1.5 font-mono text-xs">{t.ticketId}</td>
                      <td className="px-4 py-1.5">{t.vehicleNumber}</td>
                      <td className="px-4 py-1.5">{t.centerName}{dist && tab === 'Assigned Cases' && <span className="ml-1 text-[11px] text-slate-400">· {dist}{freshness !== 'live' ? ' (from last known)' : ''}</span>}</td>
                      <td className="px-4 py-1.5 max-w-[260px] truncate" title={t.issue}>{t.issue}</td>
                      <td className="px-4 py-1.5">{t.priority}</td>
                      <td className="px-4 py-1.5">{t.status}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        );
      })()}

      {/* ── Spare Bag ── */}
      {tab === 'Spare Bag' && (
        <Empty title="Spare bag is not set up yet" hint="Technician inventory is part of the Spare Management phase. No stock figures are shown until real inventory records exist." />
      )}

      {/* ── Device Health ── */}
      {tab === 'Device Health' && (
        <div className="rounded-xl border border-slate-200 bg-white p-4 grid sm:grid-cols-3 gap-4">
          <Field label="Last GPS update" value={location ? formatDateTime(location.updated_at) : gpsStatus} muted={!location} />
          <Field label="GPS accuracy" value={location?.accuracy != null ? `±${Math.round(location.accuracy)} m` : UNAVAILABLE} muted={location?.accuracy == null} />
          <Field label="Device model" value={UNAVAILABLE} muted />
          <Field label="Android version" value={UNAVAILABLE} muted />
          <Field label="App version" value={UNAVAILABLE} muted />
          <Field label="Battery %" value={phoneSeen&&!reading?'Waiting for phone update':batteryText(reading)} muted={reading?.battery==null} />
          <Field label="Charging" value={reading?.charging==null?UNAVAILABLE:reading.charging?"Yes":"No"} muted={reading?.charging==null} />
          <Field label="GPS permission" value={UNAVAILABLE} muted />
          <Field label="Network" value={UNAVAILABLE} muted />
          <p className="sm:col-span-3 text-xs text-slate-400">
            {reading ? 'Phone updated '+formatDateTime(reading.battery_at||reading.seen_at) : 'Unlock history above to see saved battery readings from opted-in shifts.'}
          </p>
        </div>
      )}

      {/* ── Performance ── */}
      {tab === 'Performance' && (
        <div className="rounded-xl border border-slate-200 bg-white p-4 grid sm:grid-cols-4 gap-4">
          <Field label="Assigned cases" value={tickets.length} />
          <Field label="Completed cases" value={done.length} />
          <Field label="Pending cases" value={open.length} />
          <Field label="Completion rate" value={tickets.length ? `${Math.round((done.length / tickets.length) * 100)}%` : '—'} muted={!tickets.length} />
          <Field label="Active time" value={activeDuration ?? '—'} />
          <Field label="Attendance records" value={attendance.length} />
          <Field label="Present days" value={attendance.filter(a => a.status === 'Present').length} />
          <Field label="Response / repair time" value={UNAVAILABLE} muted />
          <Field label="First-time fix rate" value={UNAVAILABLE} muted />
          <p className="sm:col-span-4 text-xs text-slate-400">
            Only counts derived from recorded tickets and attendance are shown. Time-based metrics need status timestamps that are not captured yet.
          </p>
        </div>
      )}

      {/* ── Scorecard ── */}
      {tab === 'Scorecard' && <ScorecardTab tech={tech} techIds={techIds ?? [tech.id]} gpsVisits={visits} />}
    </div>
  );
};


