import React, { useMemo, useState } from 'react';
import {
  Battery,
  BatteryCharging,
  BatteryLow,
  Building2,
  ChevronDown,
  ChevronRight,
  Clock,
  ExternalLink,
  MapPin,
  Navigation,
  RefreshCw,
  Search,
  UserCheck,
} from 'lucide-react';
import type { AttendanceRecord, Center, Technician, Ticket } from '../../../types';
import { localDate } from '../../../lib/date';
import { activeTime, getActivitySplit, activityNow } from './activeTime';
import type { Reading } from './ShiftPanel';
import {
  FRESHNESS_STYLE,
  Freshness,
  classifyFreshness,
  formatAgo,
  formatDateTime,
  normEid,
} from './monitorUtils';

const DONE_STATUSES = new Set(['Resolved', 'Closed']);

type FilterId = 'all' | Freshness | 'low_battery' | 'at_center' | 'traveling' | 'idle';

interface Props {
  openStatus: 'idle' | 'active' | 'unavailable' | 'error';
  openRows: Reading[];
  readings: Map<string, Reading>;
  technicians: Technician[];
  idsFor: (eid: string) => string[];
  centers: Center[];
  tickets: Ticket[];
  attendance: AttendanceRecord[];
  now: number;
  onSelect: (eid: string) => void;
  legacyPanels: React.ReactNode;
}

function initialsOf(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'T';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

function batteryTone(pct: number | null | undefined) {
  if (pct == null) return { bar: 'bg-slate-300', text: 'text-slate-400', chip: 'bg-slate-50 text-slate-500 border-slate-200' };
  if (pct <= 20) return { bar: 'bg-rose-500', text: 'text-rose-700', chip: 'bg-rose-50 text-rose-700 border-rose-200' };
  if (pct <= 40) return { bar: 'bg-amber-500', text: 'text-amber-700', chip: 'bg-amber-50 text-amber-700 border-amber-200' };
  return { bar: 'bg-emerald-500', text: 'text-emerald-700', chip: 'bg-emerald-50 text-emerald-700 border-emerald-200' };
}

export const SessionTrackingView: React.FC<Props> = ({
  openStatus,
  openRows,
  readings,
  technicians,
  idsFor,
  centers,
  tickets,
  attendance,
  now,
  onSelect,
  legacyPanels,
}) => {
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<FilterId>('all');
  const [showLegacy, setShowLegacy] = useState(false);
  const legacyExpanded = showLegacy || openStatus === 'unavailable';

  const today = localDate(new Date(now));

  const sessions = useMemo(() => {
    const byEid = new Map<string, Reading>();
    for (const r of openRows) {
      const id = normEid(r.employee_id);
      if (!id) continue;
      byEid.set(id, readings.get(id) ?? r);
    }
    for (const [id, r] of readings.entries()) {
      if (!byEid.has(id) && !r.saved) {
        byEid.set(id, r);
      }
    }

    return Array.from(byEid.entries())
      .map(([eid, row]) => {
        const tech = technicians.find(t => normEid(t.employeeId) === eid) ?? null;
        const internalIds = idsFor(eid);
        const freshness = classifyFreshness(row.seen_at, now);
        const split = getActivitySplit(eid, today);

        const mode=activityNow(split,now);
        const currentCenter=mode==='In DC'?split?.lastCenterName:null;

        const att = attendance.find(a => normEid(a.employeeId) === eid && a.date === today) ?? null;
        const openTickets = tickets.filter(
          t => !DONE_STATUSES.has(t.status) && t.assignedTechnicianId && internalIds.includes(t.assignedTechnicianId),
        ).length;

        const hasGps = row.lat != null && row.lng != null && !!row.fix_at && now-Date.parse(row.fix_at)<=300000;
        const activeSeconds = row.active_seconds ?? null;

        return {
          eid,
          name: tech?.name || eid,
          tech,
          row,
          freshness,
          split,
          currentCenter,
          mode, isAtCenter: mode==='In DC',
          att,
          openTickets,
          hasGps,
          activeSeconds,
        };
      })
      .sort((a, b) => Date.parse(b.row.seen_at) - Date.parse(a.row.seen_at));
  }, [openRows, readings, technicians, idsFor, centers, tickets, attendance, now, today]);

  const stats = useMemo(() => {
    const total = sessions.length;
    const live = sessions.filter(s => s.freshness === 'live').length;
    const atCenter = sessions.filter(s => s.mode==='In DC').length;
    const traveling = sessions.filter(s => s.mode==='Traveling').length;
    const lowBattery = sessions.filter(s => s.row.battery != null && s.row.battery <= 20).length;
    return { total, live, atCenter, traveling, lowBattery, idle:sessions.filter(s=>s.mode==='Idle').length };
  }, [sessions]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return sessions.filter(s => {
      if (filter === 'low_battery' && !(s.row.battery != null && s.row.battery <= 20)) return false;
      if (filter === 'at_center' && !(s.mode==='In DC')) return false;
      if (filter==='idle' && s.mode!=='Idle')return false;
      if (filter === 'traveling' && !(s.mode==='Traveling')) return false;
      if (['live', 'delayed', 'stale', 'offline', 'none'].includes(filter) && s.freshness !== filter) return false;
      if (q) {
        return (
          s.name.toLowerCase().includes(q) ||
          s.eid.toLowerCase().includes(q) ||
          (s.tech?.city ?? '').toLowerCase().includes(q) ||
          (s.currentCenter ?? '').toLowerCase().includes(q)
        );
      }
      return true;
    });
  }, [sessions, query, filter]);

  const filterOptions: { id: FilterId; label: string; count?: number }[] = [
    { id: 'all', label: 'All', count: stats.total },
    { id: 'live', label: 'Live', count: stats.live },
    { id: 'at_center', label: 'In DC', count: stats.atCenter },
    { id:'idle', label:'Idle', count:stats.idle },
    { id: 'traveling', label: 'Traveling', count: stats.traveling },
    { id: 'low_battery', label: 'Low Battery', count: stats.lowBattery },
    { id: 'offline', label: 'Offline' },
  ];

  return (
    <div className="space-y-5">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">Session Tracking</h1>
          <p className="text-xs text-slate-500 mt-0.5">
            {openStatus === 'active'
              ? 'Live Android phone sessions, battery health, active duration, and center vs. travel time'
              : 'Waiting for open phone feed — use manual roster or shift codes below if needed'}
          </p>
          <p className="text-xs text-slate-500 mt-1">
            Activity time covers GPS observed in this tab today. Open Route History for saved periods.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <span
            className={`inline-flex items-center gap-1.5 text-xs font-semibold px-3 py-1.5 rounded-full border ${
              openStatus === 'active'
                ? 'bg-emerald-50 border-emerald-200 text-emerald-700'
                : openStatus === 'error'
                ? 'bg-amber-50 border-amber-200 text-amber-700'
                : 'bg-slate-50 border-slate-200 text-slate-600'
            }`}
          >
            <RefreshCw className={`w-3.5 h-3.5 ${openStatus === 'active' ? 'text-emerald-600' : 'text-slate-400'}`} />
            {openStatus === 'active' ? 'Open feed · 5s refresh' : openStatus === 'error' ? 'Retrying feed…' : 'Open feed unavailable'}
          </span>
        </div>
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-5 gap-3">
        <button
          onClick={() => setFilter('all')}
          className={`text-left rounded-xl border bg-white p-4 transition hover:border-slate-300 ${
            filter === 'all' ? 'border-slate-900 ring-1 ring-slate-900/10' : 'border-slate-200'
          }`}
        >
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-500">Phones</span>
            <Clock className="w-4 h-4 text-slate-400" />
          </div>
          <div className="text-2xl font-bold text-slate-900 tabular-nums mt-1">{stats.total}</div>
          <div className="text-[11px] text-slate-400 mt-0.5">Reporting via open feed</div>
        </button>

        <button
          onClick={() => setFilter(filter === 'live' ? 'all' : 'live')}
          className={`text-left rounded-xl border bg-white p-4 transition hover:border-emerald-300 ${
            filter === 'live' ? 'border-emerald-600 ring-1 ring-emerald-500/20' : 'border-slate-200'
          }`}
        >
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-emerald-700">Live Now</span>
            <span className="w-2.5 h-2.5 rounded-full bg-emerald-500" />
          </div>
          <div className="text-2xl font-bold text-emerald-700 tabular-nums mt-1">{stats.live}</div>
          <div className="text-[11px] text-slate-400 mt-0.5">Checked in ≤ 2 min ago</div>
        </button>

        <button
          onClick={() => setFilter(filter === 'at_center' ? 'all' : 'at_center')}
          className={`text-left rounded-xl border bg-white p-4 transition hover:border-blue-300 ${
            filter === 'at_center' ? 'border-blue-600 ring-1 ring-blue-500/20' : 'border-slate-200'
          }`}
        >
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-blue-700">In DC</span>
            <Building2 className="w-4 h-4 text-blue-500" />
          </div>
          <div className="text-2xl font-bold text-blue-700 tabular-nums mt-1">{stats.atCenter}</div>
          <div className="text-[11px] text-slate-400 mt-0.5">Within 200 m geofence</div>
        </button>

        <button
          onClick={() => setFilter(filter === 'traveling' ? 'all' : 'traveling')}
          className={`text-left rounded-xl border bg-white p-4 transition hover:border-amber-300 ${
            filter === 'traveling' ? 'border-amber-600 ring-1 ring-amber-500/20' : 'border-slate-200'
          }`}
        >
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-amber-700">Traveling</span>
            <Navigation className="w-4 h-4 text-amber-500" />
          </div>
          <div className="text-2xl font-bold text-amber-700 tabular-nums mt-1">{stats.traveling}</div>
          <div className="text-[11px] text-slate-400 mt-0.5">Moving outside a DC</div>
        </button>
        <button
          onClick={() => setFilter(filter === 'idle' ? 'all' : 'idle')}
          className={`text-left rounded-xl border bg-white p-4 transition hover:border-violet-300 ${
            filter === 'idle' ? 'border-violet-600 ring-1 ring-violet-500/20' : 'border-slate-200'
          }`}
        >
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-violet-700">Idle</span>
            <Clock className="w-4 h-4 text-violet-500" />
          </div>
          <div className="text-2xl font-bold text-violet-700 tabular-nums mt-1">{stats.idle}</div>
          <div className="text-[11px] text-slate-400 mt-0.5">Stationary for 30s outside a DC</div>
        </button>
      </div>

      {/* Search + Filter bar */}
      <div className="flex flex-col md:flex-row md:items-center gap-2.5">
        <div className="relative flex-1 max-w-sm">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            value={query}
            onChange={e => setQuery(e.target.value)}
            placeholder="Search technician, ID, city or center…"
            className="w-full pl-9 pr-3 py-2 text-sm bg-white border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500"
          />
        </div>
        <div className="flex flex-wrap items-center gap-1.5">
          {filterOptions.map(opt => (
            <button
              key={opt.id}
              onClick={() => setFilter(opt.id)}
              className={`px-3 py-1.5 text-xs font-semibold rounded-lg border transition ${
                filter === opt.id
                  ? 'bg-slate-900 text-white border-slate-900'
                  : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
              }`}
            >
              {opt.label}
              {opt.count != null && (
                <span className={`ml-1.5 tabular-nums ${filter === opt.id ? 'text-slate-300' : 'text-slate-400'}`}>
                  {opt.count}
                </span>
              )}
            </button>
          ))}
        </div>
      </div>

      {/* Session Cards */}
      {filtered.length === 0 ? (
        <div className="rounded-xl border border-dashed border-slate-300 bg-white py-12 px-6 text-center">
          <Clock className="w-8 h-8 text-slate-300 mx-auto mb-2" />
          <div className="text-sm font-semibold text-slate-700">
            {sessions.length === 0 ? 'No phone sessions reported yet' : 'No sessions match your filter'}
          </div>
          <p className="text-xs text-slate-400 mt-1 max-w-md mx-auto">
            {sessions.length === 0
              ? 'Active Android check-ins from the open feed will appear here automatically every 5 seconds.'
              : 'Try clearing your search or switching back to All sessions.'}
          </p>
          {sessions.length > 0 && (
            <button
              onClick={() => {
                setQuery('');
                setFilter('all');
              }}
              className="mt-3 text-xs font-semibold text-blue-700 underline"
            >
              Clear filters
            </button>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {filtered.map(s => {
            const fStyle = FRESHNESS_STYLE[s.freshness];
            const batt = batteryTone(s.row.battery);
            const pct = s.row.battery != null ? Math.max(0, Math.min(100, s.row.battery)) : null;

            return (
              <article
                key={s.eid}
                className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs hover:shadow-md hover:border-slate-300 transition flex flex-col gap-4"
              >
                {/* Card Header */}
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    <div
                      className="w-11 h-11 rounded-xl flex items-center justify-center text-white font-bold text-sm shrink-0 shadow-xs"
                      style={{ background: fStyle.color }}
                    >
                      {initialsOf(s.name)}
                    </div>
                    <div className="min-w-0">
                      <div className="font-bold text-slate-900 truncate text-sm">{s.name}</div>
                      <div className="text-xs text-slate-500 truncate">
                        {s.eid}
                        {s.tech?.city ? ` · ${s.tech.city}` : ''}
                        {s.tech?.zone ? ` · ${s.tech.zone}` : ''}
                      </div>
                    </div>
                  </div>
                  <span className={`shrink-0 text-[11px] font-semibold px-2.5 py-1 rounded-full border ${fStyle.badge}`}>
                    {fStyle.label} · {formatAgo(s.row.seen_at, now)}
                  </span>
                </div>

                {/* Battery bar */}
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between text-xs">
                    <span className={`inline-flex items-center gap-1.5 font-semibold ${batt.text}`}>
                      {s.row.charging ? (
                        <BatteryCharging className="w-4 h-4" />
                      ) : pct != null && pct <= 20 ? (
                        <BatteryLow className="w-4 h-4" />
                      ) : (
                        <Battery className="w-4 h-4" />
                      )}
                      {pct != null ? `${pct}%` : 'Battery unavailable'}
                      {s.row.charging === true && <span className="font-normal text-slate-500">· Charging</span>}
                      {s.row.charging === false && <span className="font-normal text-slate-500">· On battery</span>}
                    </span>
                    <span className="text-[11px] text-slate-400">
                      Phone updated {formatDateTime(s.row.seen_at)}
                    </span>
                  </div>
                  <div className="w-full h-2 bg-slate-100 rounded-full overflow-hidden">
                    <div
                      className={`h-full rounded-full transition-all ${batt.bar}`}
                      style={{ width: `${pct ?? 0}%` }}
                    />
                  </div>
                </div>

                {/* Time Split: Active / In DC / Traveling */}
                <div className="grid grid-cols-2 gap-2">
                  <div className="rounded-xl bg-violet-50 border border-violet-100 px-3 py-2">
                    <div className="text-[10px] font-bold uppercase tracking-wider text-violet-700">Idle</div>
                    <div className="text-sm font-bold tabular-nums">{activeTime(s.split?.idleSeconds)}</div>
                  </div>
                  <div className="rounded-xl bg-slate-50 border border-slate-100 px-3 py-2">
                    <div className="text-[10px] font-bold uppercase tracking-wider text-slate-400">Active</div>
                    <div className="text-sm font-bold text-slate-900 tabular-nums mt-0.5">
                      {activeTime(s.activeSeconds)}
                    </div>
                  </div>
                  <div className="rounded-xl bg-blue-50/70 border border-blue-100 px-3 py-2">
                    <div className="text-[10px] font-bold uppercase tracking-wider text-blue-600">In DC</div>
                    <div className="text-sm font-bold text-blue-900 tabular-nums mt-0.5">
                      {s.split ? activeTime(s.split.atCenterSeconds) : '—'}
                    </div>
                  </div>
                  <div className="rounded-xl bg-amber-50/70 border border-amber-100 px-3 py-2">
                    <div className="text-[10px] font-bold uppercase tracking-wider text-amber-700">Traveling</div>
                    <div className="text-sm font-bold text-amber-900 tabular-nums mt-0.5">
                      {s.split ? activeTime(s.split.travelingSeconds) : '—'}
                    </div>
                  </div>
                </div>

                {/* Location + Attendance + Cases */}
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 text-xs pt-2 border-t border-slate-100">
                  <div className="flex items-start gap-2 min-w-0">
                    {s.isAtCenter ? (
                      <Building2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
                    ) : (
                      <MapPin className="w-4 h-4 text-slate-400 shrink-0 mt-0.5" />
                    )}
                    <div className="min-w-0">
                      <div className="font-semibold text-slate-800 truncate">
                        {s.currentCenter ? 'In DC · '+s.currentCenter : s.mode ?? 'Waiting for GPS'}
                      </div>
                      {s.hasGps && (
                        <div className="text-[11px] text-slate-400">
                          GPS {formatAgo(s.row.fix_at, now)}
                          {s.row.accuracy != null ? ` · ±${Math.round(s.row.accuracy)} m` : ''}
                        </div>
                      )}
                    </div>
                  </div>

                  <div className="flex items-start gap-2 min-w-0">
                    <UserCheck className={`w-4 h-4 shrink-0 mt-0.5 ${s.att ? 'text-emerald-600' : 'text-slate-300'}`} />
                    <div className="min-w-0">
                      <div className="font-semibold text-slate-800 truncate">
                        {s.att ? `${s.att.status}${s.att.checkInTime ? ` · ${s.att.checkInTime}` : ''}` : 'Attendance unmarked'}
                      </div>
                      <div className="text-[11px] text-slate-400">
                        {s.openTickets} open ticket{s.openTickets === 1 ? '' : 's'}
                      </div>
                    </div>
                  </div>
                </div>

                {/* Actions */}
                <div className="flex flex-wrap items-center gap-2 pt-1">
                  {s.tech && (
                    <button
                      onClick={() => onSelect(s.eid)}
                      className="flex-1 sm:flex-none px-4 py-2 rounded-lg bg-slate-900 text-white text-xs font-semibold hover:bg-slate-800 transition"
                    >
                      Open dashboard
                    </button>
                  )}
                  {s.hasGps && (
                    <a
                      href={`https://www.google.com/maps/search/?api=1&query=${s.row.lat},${s.row.lng}`}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-slate-200 bg-white text-slate-700 text-xs font-semibold hover:bg-slate-50 transition"
                    >
                      Google Maps <ExternalLink className="w-3.5 h-3.5" />
                    </a>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}

      {/* Collapsible legacy/manual controls */}
      <div className="rounded-xl border border-slate-200 bg-white overflow-hidden">
        <button
          onClick={() => setShowLegacy(v => !v)}
          className="w-full px-4 py-3 flex items-center justify-between text-left hover:bg-slate-50 transition"
        >
          <div>
            <div className="text-xs font-bold text-slate-700 uppercase tracking-wider">
              Manual Roster, Shift Codes & 24-Hour History
            </div>
            <div className="text-[11px] text-slate-400 mt-0.5">
              Staff history · last 7 days, dispatcher roster and legacy shift access
            </div>
          </div>
          {legacyExpanded ? (
            <ChevronDown className="w-4 h-4 text-slate-400 shrink-0" />
          ) : (
            <ChevronRight className="w-4 h-4 text-slate-400 shrink-0" />
          )}
        </button>
        {legacyExpanded && (
          <div className="p-4 pt-0 space-y-4 border-t border-slate-100 mt-1">
            {legacyPanels}
          </div>
        )}
      </div>
    </div>
  );
};
