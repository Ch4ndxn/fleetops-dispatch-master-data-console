import React, { useMemo, useState } from 'react';
import { getAttendance, getTechnicians, getTickets, getVisitLogs } from '../../../services/storage';
import { Technician } from '../../../types';
import { Period, computeScorecard } from './scorecard';
import { dedupeTechnicians, normEid } from './monitorUtils';

interface GpsVisit { ticket_id: string; action: string; visited_at: string }

interface Props {
  tech: Technician;
  techIds: string[];
  /** GPS arrived/completed events already loaded for this technician */
  gpsVisits: GpsVisit[];
}

const PERIODS: { id: Period; label: string }[] = [
  { id: '7', label: 'Last 7 days' }, { id: '30', label: 'Last 30 days' },
  { id: '90', label: 'Last 90 days' }, { id: 'all', label: 'All time' },
];

const TONE = {
  good: { ring: '#16a34a', badge: 'bg-emerald-100 text-emerald-700 border-emerald-200' },
  ok:   { ring: '#2563eb', badge: 'bg-blue-100 text-blue-700 border-blue-200' },
  warn: { ring: '#d97706', badge: 'bg-amber-100 text-amber-700 border-amber-200' },
  bad:  { ring: '#dc2626', badge: 'bg-rose-100 text-rose-700 border-rose-200' },
  none: { ring: '#94a3b8', badge: 'bg-slate-100 text-slate-500 border-slate-200' },
};
const barColor = (s: number) => (s >= 85 ? '#16a34a' : s >= 70 ? '#2563eb' : s >= 50 ? '#d97706' : '#dc2626');

export const ScorecardTab: React.FC<Props> = ({ tech, techIds, gpsVisits }) => {
  const [period, setPeriod] = useState<Period>('30');
  const eid = normEid(tech.employeeId);

  const data = useMemo(() => ({
    tickets: getTickets(), attendance: getAttendance(), visitLogs: getVisitLogs(),
  }), []);

  const card = useMemo(() => computeScorecard({
    employeeId: eid, ticketIds: techIds, period, ...data,
  }), [eid, techIds, period, data]);

  // Rank among technicians in the same city, same period, same rules.
  const rank = useMemo(() => {
    const peers = dedupeTechnicians(getTechnicians()).filter(p => p.tech.city === tech.city);
    const scores = peers
      .map(p => ({ eid: normEid(p.tech.employeeId), score: computeScorecard({ employeeId: normEid(p.tech.employeeId), ticketIds: p.ids, period, ...data }).overall }))
      .filter((s): s is { eid: string; score: number } => s.score !== null)
      .sort((a, b) => b.score - a.score);
    const idx = scores.findIndex(s => s.eid === eid);
    return idx >= 0 ? { pos: idx + 1, of: scores.length } : null;
  }, [tech.city, period, data, eid]);

  // Average on-site time: GPS "arrived" → "completed" for the same ticket
  const onSite = useMemo(() => {
    const since = period === 'all' ? 0 : Date.now() - Number(period) * 86_400_000;
    const byTicket = new Map<string, { a?: number; c?: number }>();
    gpsVisits.forEach(v => {
      const t = new Date(v.visited_at).getTime();
      if (t < since) return;
      const e = byTicket.get(v.ticket_id) ?? {};
      if (v.action === 'arrived') e.a = Math.min(e.a ?? Infinity, t);
      if (v.action === 'completed') e.c = Math.max(e.c ?? 0, t);
      byTicket.set(v.ticket_id, e);
    });
    const mins = Array.from(byTicket.values())
      .filter(e => e.a !== undefined && e.c !== undefined && (e.c as number) > (e.a as number))
      .map(e => ((e.c as number) - (e.a as number)) / 60000);
    return mins.length ? { avg: Math.round(mins.reduce((a, b) => a + b, 0) / mins.length), n: mins.length } : null;
  }, [gpsVisits, period]);

  const tone = TONE[card.rating.tone];
  const R = 42, C = 2 * Math.PI * R;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <select value={period} onChange={e => setPeriod(e.target.value as Period)}
          className="border border-slate-300 rounded-lg px-2 py-1.5 text-sm bg-white">
          {PERIODS.map(p => <option key={p.id} value={p.id}>{p.label}</option>)}
        </select>
        <span className="text-xs text-slate-400">Calculated live from recorded tickets, attendance and visit outcomes</span>
      </div>

      <div className="rounded-2xl border border-slate-200 bg-white p-5 flex flex-wrap items-center gap-6">
        <svg width="110" height="110" viewBox="0 0 110 110" role="img" aria-label={`Overall score ${card.overall ?? 'unavailable'}`}>
          <circle cx="55" cy="55" r={R} fill="none" stroke="#e2e8f0" strokeWidth="9" />
          {card.overall !== null && (
            <circle cx="55" cy="55" r={R} fill="none" stroke={tone.ring} strokeWidth="9" strokeLinecap="round"
              strokeDasharray={`${(card.overall / 100) * C} ${C}`} transform="rotate(-90 55 55)" />
          )}
          <text x="55" y="55" textAnchor="middle" dominantBaseline="central" fontSize={card.overall === null ? 12 : 28} fontWeight="700" fill="#0f172a">
            {card.overall ?? 'N/A'}
          </text>
        </svg>
        <div className="space-y-1.5">
          <span className={`inline-block text-sm font-semibold px-3 py-1 rounded-full border ${tone.badge}`}>{card.rating.label}</span>
          <div className="text-sm text-slate-600">
            {card.overall === null
              ? 'There is not enough recorded activity in this period to score this technician.'
              : `Based on ${card.scoredCount} of ${card.metrics.length} metrics that have data.`}
          </div>
          {rank && <div className="text-sm text-slate-600">Rank <b>#{rank.pos}</b> of {rank.of} scored technicians in {tech.city}</div>}
        </div>
      </div>

      <div className="grid md:grid-cols-2 gap-3">
        {card.metrics.map(m => (
          <div key={m.key} className="rounded-xl border border-slate-200 bg-white p-4">
            <div className="flex items-baseline justify-between">
              <div className="text-sm font-semibold text-slate-800">{m.label}</div>
              <div className={`text-lg font-bold ${m.score === null ? 'text-slate-400 italic text-sm font-medium' : 'text-slate-900'}`}>{m.display}</div>
            </div>
            <div className="mt-2 h-2 rounded-full bg-slate-100 overflow-hidden">
              {m.score !== null && <div className="h-full rounded-full" style={{ width: `${m.score}%`, background: barColor(m.score) }} />}
            </div>
            <div className="mt-2 text-xs text-slate-500">{m.detail}</div>
          </div>
        ))}
      </div>

      <div className="rounded-xl border border-slate-200 bg-white p-4 grid grid-cols-2 md:grid-cols-4 gap-4">
        {[
          ['Cases resolved', String(card.info.resolved)],
          ['Open (technician-controlled)', String(card.info.openControllable)],
          ['Waiting on spares', String(card.info.pendingSpares)],
          ['Days present', String(card.info.presentDays)],
          ['Cases per working day', card.info.casesPerWorkingDay !== null ? String(card.info.casesPerWorkingDay) : 'Data Unavailable'],
          ['Avg ticket age at closure', card.info.avgTicketAgeHours !== null ? `${card.info.avgTicketAgeHours} h (approx.)` : 'Data Unavailable'],
          ['Avg on-site time (GPS)', onSite ? `${onSite.avg} min (${onSite.n} visits)` : 'Data Unavailable'],
          ['Visit outcomes logged', String(card.info.visitsLogged)],
        ].map(([l, v]) => (
          <div key={l}>
            <div className="text-[10px] font-bold uppercase tracking-wider text-slate-400">{l}</div>
            <div className={`text-sm mt-0.5 ${v === 'Data Unavailable' ? 'text-slate-400 italic' : 'text-slate-800 font-medium'}`}>{v}</div>
          </div>
        ))}
      </div>

      <div className="text-[11px] text-slate-400 space-y-1">
        <p>Score weights: Attendance 25 · Case completion 35 · First-time fix 25 · Repeat-free repairs 15. Metrics with no data are left out and the remaining weights are rebalanced.</p>
        <p>GPS availability is never penalised. Cases waiting on spares are treated as external delays and excluded from completion. Ticket age at closure uses the last-updated time, so treat it as approximate; it is not part of the score.</p>
      </div>
    </div>
  );
};
