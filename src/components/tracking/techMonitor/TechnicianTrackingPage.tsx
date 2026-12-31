import {phoneActivity,phoneStatus} from './phoneActivity';
import {activeTime, activityNow, getActivitySplit} from './activeTime';
import {DispatcherRoster,type Row} from './DispatcherRoster';
import {useShifts,batteryText} from './ShiftPanel';
import React, { useEffect, useMemo, useState } from 'react';
import { LayoutGrid, List, Search, Wifi, WifiOff } from 'lucide-react';
import { getAttendance, getCenters, getTechnicians, getTickets, subscribeToDataChanges } from '../../../services/storage';
import { Technician } from '../../../types';
import { TechnicianDashboard } from './TechnicianDashboard';
import { SessionTrackingView } from './SessionTrackingView';
import { useLatestLocations } from './useLatestLocations';
import {
  FRESHNESS_STYLE, Freshness, GEOFENCE_RADIUS_M, classifyFreshness, dedupeTechnicians, describeFreshness, formatAgo, haversineM, normEid,
} from './monitorUtils';

const DONE = new Set(['Resolved', 'Closed']);
const FILTERS: { id: 'all' | Freshness; label: string }[] = [
  { id: 'all', label: 'All' }, { id: 'live', label: 'Live' }, { id: 'delayed', label: 'Delayed' },
  { id: 'stale', label: 'Stale' }, { id: 'offline', label: 'Offline' }, { id: 'none', label: 'No signal' },
];

export const SessionTrackingPage = () => <TechnicianTrackingPage sessionsOnly />;
export const TechnicianTrackingPage: React.FC<{sessionsOnly?:boolean}> = ({sessionsOnly=false}) => {
  const [rawTechs, setRawTechs] = useState<Technician[]>(() => getTechnicians());
  useEffect(() => subscribeToDataChanges(() => setRawTechs(getTechnicians())), []);
  const deduped = useMemo(() => dedupeTechnicians(rawTechs), [rawTechs]);
  const technicians = useMemo(() => deduped.map(d => d.tech), [deduped]);
  const idsFor = (eid: string) => deduped.find(d => normEid(d.tech.employeeId) === eid)?.ids ?? [];

  const { locations:legacy, status, loaded, error } = useLatestLocations();
  const {locations,readings,panel,allowed,historyKey,openStatus,openRows}=useShifts(legacy);
  const [connected,setConnected]=useState<Row[]>([]);
  const now=Date.now();
  const phones=phoneActivity(connected,Array.from(readings.values()).filter(r=>!r.saved),now);
  const statusFor=(id:string)=>phoneStatus(phones.get(id)?.seen_at,locations.get(id)?.updated_at,now);
  const labelFor=(f:Freshness)=>f==='none'?'No signal':FRESHNESS_STYLE[f].label;
  const checkIn=(id:string)=>phones.get(id)?.seen_at;
  const gpsText=(id:string,ts?:string)=>ts?'GPS · '+describeFreshness(ts):checkIn(id)&&!readings.get(id)?'Waiting for GPS':'No GPS available';
  const battery=(id:string)=>checkIn(id)&&!readings.get(id)?'Battery unavailable':batteryText(readings.get(id));
  const duration=(id:string)=>activeTime(phones.get(id)?.active_seconds??readings.get(id)?.active_seconds);
  const [, setTick] = useState(0);
  useEffect(() => { const t = setInterval(() => setTick(x => x + 1), 5_000); return () => clearInterval(t); }, []);

  const [selected, setSelected] = useState<string | null>(null);
  const [q, setQ] = useState('');
  const [city, setCity] = useState('');
  const [fresh, setFresh] = useState<'all' | Freshness>('all');
  const [view, setView] = useState<'cards' | 'table'>('cards');

  const tickets = useMemo(() => getTickets(), []);
  const centers = useMemo(() => getCenters().filter(c => c.latitude && c.longitude), []);
  const attendance = useMemo(() => getAttendance(), [rawTechs]); // eslint-disable-line react-hooks/exhaustive-deps
  const cities = useMemo(() => Array.from(new Set(technicians.map(t => t.city).filter(Boolean))).sort(), [technicians]);

  const rows = useMemo(() => technicians
    .filter(t => t.employeeId)
    .map(t => {
      const eid = normEid(t.employeeId);
      const ids = idsFor(eid);
      const loc = locations.get(eid);
      const gps = classifyFreshness(loc?.updated_at);
      const f = statusFor(eid);
      const mine = tickets.filter(k => k.assignedTechnicianId && ids.includes(k.assignedTechnicianId));
      const pending = mine.filter(k => !DONE.has(k.status)).length;
      let centre: string | null = null;
      if (loc) {
        for (const c of centers) {
          if (haversineM(loc.lat, loc.lng, c.latitude, c.longitude) <= GEOFENCE_RADIUS_M) { centre = c.name; break; }
        }
      }
      return { t, eid, loc, f, gps, assigned: mine.length, pending, centre };
    })
    .filter(r => (!city || r.t.city === city) && (fresh === 'all' || r.f === fresh))
    .filter(r => {
      const s = q.trim().toLowerCase();
      return !s || r.t.name.toLowerCase().includes(s) || r.eid.toLowerCase().includes(s) || (r.t.phone ?? '').includes(s);
    })
    .sort((a, b) => a.t.name.localeCompare(b.t.name)),
  // eslint-disable-next-line react-hooks/exhaustive-deps
  [technicians, locations, phones, tickets, centers, city, fresh, q, Math.floor(Date.now() / 5_000)]);

  const selectedTech = selected ? technicians.find(t => normEid(t.employeeId) === selected) : null;
  if (selectedTech) {
    return (
      <div className="space-y-4"><DispatcherRoster key="dispatcher" onRows={setConnected} people={technicians} select={setSelected} /><React.Fragment key="readings">{panel}</React.Fragment><TechnicianDashboard key={selected+String(allowed)} historyAllowed={allowed} historyKey={historyKey}
        phoneSeen={checkIn(selected!)} activeDuration={duration(selected!)} reading={readings.get(selected!)}
        tech={selectedTech}
        techIds={idsFor(selected!)}
        location={locations.get(selected!)}
        technicians={technicians.filter(t => t.employeeId)}
        onSelect={setSelected}
        onBack={() => setSelected(null)}
      /></div>
    );
  }

  if (sessionsOnly) return (
    <SessionTrackingView
      openStatus={openStatus}
      openRows={openRows}
      readings={readings}
      technicians={technicians}
      idsFor={idsFor}
      centers={centers}
      tickets={tickets}
      attendance={attendance}
      now={now}
      onSelect={setSelected}
      legacyPanels={
        <>
          <DispatcherRoster key="dispatcher" onRows={setConnected} people={technicians} select={setSelected} />
          <React.Fragment key="readings">{panel}</React.Fragment>
        </>
      }
    />
  );

  const counts = (id: Freshness) => technicians.filter(t => t.employeeId && statusFor(normEid(t.employeeId)) === id).length;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Technician Tracking</h1>
          <p className="text-xs text-slate-500">Last known location, visits and cases for every technician</p>
        </div>
        <span className={`ml-auto flex items-center gap-1 text-xs px-2.5 py-1 rounded-full border ${
          status === 'connected' ? 'bg-emerald-50 text-emerald-700 border-emerald-200' : 'bg-slate-50 text-slate-500 border-slate-200'}`}>
          {status === 'connected' ? <Wifi size={12} /> : <WifiOff size={12} />}
          {status === 'connected' ? 'Realtime connected' : status === 'disabled' ? 'Database not configured' : status === 'error' ? 'Realtime error' : 'Connecting…'}
        </span>
      </div>

      {error && <div className="text-xs rounded-lg bg-rose-50 border border-rose-200 text-rose-700 px-3 py-2">Could not load locations: {error}</div>}

      <DispatcherRoster key="dispatcher" onRows={setConnected} people={technicians} select={setSelected} />
      <React.Fragment key="readings">{panel}</React.Fragment>
      <div className="text-xs text-slate-600">{openStatus==='active'?'Phone battery, charging status, and GPS load automatically from the open feed (last known reading shown even when delayed or offline).':'Phone activity · Live within 45 seconds, delayed up to 5 minutes. GPS is shown separately. Unlock the dispatcher roster above to include Android check-ins.'}</div>
      <div className="grid grid-cols-2 sm:grid-cols-5 gap-2">
        {(['live', 'delayed', 'stale', 'offline', 'none'] as Freshness[]).map(id => (
          <button key={id} onClick={() => setFresh(fresh === id ? 'all' : id)}
            className={`rounded-xl border px-3 py-2 text-left ${fresh === id ? 'ring-2 ring-blue-500' : ''} ${FRESHNESS_STYLE[id].badge}`}>
            <div className="text-[10px] font-bold uppercase tracking-wider opacity-70">{labelFor(id)}</div>
            <div className="text-xl font-bold">{counts(id)}</div>
          </button>
        ))}
      </div>

      {/* Filters */}
      <div className="flex flex-wrap items-center gap-2">
        <div className="relative">
          <Search size={14} className="absolute left-2.5 top-2.5 text-slate-400" />
          <input value={q} onChange={e => setQ(e.target.value)} placeholder="Search name, employee ID or phone"
            className="pl-8 pr-3 py-2 text-sm border border-slate-300 rounded-lg w-72 bg-white" />
        </div>
        <select value={city} onChange={e => setCity(e.target.value)} className="border border-slate-300 rounded-lg px-2 py-2 text-sm bg-white">
          <option value="">All cities</option>
          {cities.map(c => <option key={c} value={c}>{c}</option>)}
        </select>
        <select value={fresh} onChange={e => setFresh(e.target.value as 'all' | Freshness)} className="border border-slate-300 rounded-lg px-2 py-2 text-sm bg-white">
          {FILTERS.map(f => <option key={f.id} value={f.id}>{f.label}</option>)}
        </select>
        <div className="ml-auto flex rounded-lg border border-slate-300 overflow-hidden">
          <button onClick={() => setView('cards')} className={`p-2 ${view === 'cards' ? 'bg-slate-800 text-white' : 'bg-white text-slate-500'}`} title="Cards"><LayoutGrid size={15} /></button>
          <button onClick={() => setView('table')} className={`p-2 ${view === 'table' ? 'bg-slate-800 text-white' : 'bg-white text-slate-500'}`} title="Table"><List size={15} /></button>
        </div>
      </div>

      {!loaded ? (
        <div className="grid sm:grid-cols-2 xl:grid-cols-3 gap-3">
          {Array.from({ length: 6 }).map((_, i) => <div key={i} className="h-32 rounded-2xl bg-slate-100 animate-pulse" />)}
        </div>
      ) : rows.length === 0 ? (
        <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 py-12 text-center text-sm text-slate-500">
          No technicians match the current filters.
        </div>
      ) : view === 'cards' ? (
        <div className="grid sm:grid-cols-2 xl:grid-cols-3 gap-3">
          {rows.map(r => (
            <button key={r.t.id} onClick={() => setSelected(r.eid)}
              className="text-left rounded-2xl border border-slate-200 bg-white p-4 hover:shadow-md hover:border-blue-300 transition">
              <div className="flex items-start gap-3">
                <span className="mt-1.5 w-3 h-3 rounded-full shrink-0" style={{ background: FRESHNESS_STYLE[r.f].color }} />
                <div className="min-w-0 flex-1">
                  <div className="font-semibold text-slate-900 truncate">{r.t.name}</div>
                  <div className="text-xs text-slate-500">{r.eid} · {r.t.city}</div>
                </div>
                <span className={`text-[10px] font-semibold px-2 py-0.5 rounded-full border ${FRESHNESS_STYLE[r.f].badge}`}>{labelFor(r.f)}</span>
              </div>
              {checkIn(r.eid) && <div className="mt-2 text-xs">Phone update · {formatAgo(checkIn(r.eid))}</div>}
              <div className="mt-2 font-medium text-xs tabular-nums">Active time · {duration(r.eid)}</div>
              {(() => {
                const sp = getActivitySplit(r.eid);
                return sp ? (
                  <div className="mt-1 text-[11px] text-slate-500 tabular-nums">
                    {activityNow(sp) ?? 'Waiting for GPS'} · Idle {activeTime(sp.idleSeconds)} · In DC {activeTime(sp.atCenterSeconds)} · Traveling · {activeTime(sp.travelingSeconds)}
                  </div>
                ) : null;
              })()}
              <div className="mt-2 font-medium text-xs">{battery(r.eid)}</div>
              <div className="mt-3 text-xs text-slate-600">{gpsText(r.eid,r.loc?.updated_at)}</div>
              <div className="mt-1 text-xs text-slate-400">
                {r.centre ? (r.gps === 'live' || r.gps === 'delayed' ? `At ${r.centre}` : `Last known near ${r.centre}`) : r.loc?'Not at a known centre':'Centre unknown'}
              </div>
              <div className="mt-3 flex gap-4 text-xs">
                <span><b className="text-slate-800">{r.assigned}</b> <span className="text-slate-400">assigned</span></span>
                <span><b className="text-slate-800">{r.pending}</b> <span className="text-slate-400">pending</span></span>
              </div>
            </button>
          ))}
        </div>
      ) : (
        <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[640px]">
          <table className="w-full text-sm">
            <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500">
              <tr>
                <th className="text-left px-4 py-2">Technician</th><th className="text-left px-4 py-2">City</th>
                <th className="text-left px-4 py-2">Active time</th><th className="text-left px-4 py-2">Battery</th><th className="text-left px-4 py-2">Phone / GPS</th><th className="text-left px-4 py-2">Centre</th>
                <th className="text-right px-4 py-2">Assigned</th><th className="text-right px-4 py-2">Pending</th>
              </tr>
            </thead>
            <tbody>
              {rows.map(r => (
                <tr key={r.t.id} onClick={() => setSelected(r.eid)} className="border-t border-slate-100 cursor-pointer hover:bg-blue-50/40">
                  <td className="px-4 py-2"><div className="font-medium text-slate-900">{r.t.name}</div><div className="text-xs text-slate-400">{r.eid}</div></td>
                  <td className="px-4 py-2">{r.t.city}</td><td className="px-4 py-2 tabular-nums">{duration(r.eid)}</td><td className="px-4 py-2">{battery(r.eid)}</td>
                  <td className="px-4 py-2">
                    <span className="inline-block w-2 h-2 rounded-full mr-2" style={{ background: FRESHNESS_STYLE[r.f].color }} />
                    <span className="text-xs">{labelFor(r.f)} {checkIn(r.eid) && formatAgo(checkIn(r.eid))}</span>
                    <div className="text-xs">{gpsText(r.eid,r.loc?.updated_at)}</div>
                  </td>
                  <td className="px-4 py-2 text-xs text-slate-500">{activityNow(getActivitySplit(r.eid)) ?? 'Waiting for GPS'}{r.centre ? ' · '+r.centre : ''}</td>
                  <td className="px-4 py-2 text-right">{r.assigned}</td>
                  <td className="px-4 py-2 text-right">{r.pending}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};


