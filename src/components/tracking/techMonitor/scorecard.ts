/**
 * Technician scorecard — pure calculation from recorded events.
 * No metric is invented: if the inputs for a metric do not exist it is `null`,
 * it is left out of the overall score, and the UI shows "Data Unavailable".
 */
import { AttendanceRecord, Ticket, VisitLog } from '../../../types';

export type Period = '7' | '30' | '90' | 'all';

/** Relative weights of the scored metrics (re-normalised over the metrics that have data). */
export const SCORE_WEIGHTS = {
  attendance: 25,
  completion: 35,
  firstTimeFix: 25,
  repeatFree: 15,
} as const;

export type ScoredKey = keyof typeof SCORE_WEIGHTS;

export interface Metric {
  key: ScoredKey;
  label: string;
  /** 0–100, or null when there is no data */
  score: number | null;
  display: string;
  detail: string;
}

export interface Scorecard {
  metrics: Metric[];
  overall: number | null;
  scoredCount: number;
  rating: { label: string; tone: 'good' | 'ok' | 'warn' | 'bad' | 'none' };
  info: {
    resolved: number;
    openControllable: number;
    pendingSpares: number;
    presentDays: number;
    casesPerWorkingDay: number | null;
    avgTicketAgeHours: number | null;
    visitsLogged: number;
  };
}

const DONE = new Set(['Resolved', 'Closed']);
const DAY = 86_400_000;
const REPEAT_WINDOW_DAYS = 30;

const inPeriod = (iso: string | undefined, since: number | null) => {
  if (!iso) return false;
  const t = new Date(iso).getTime();
  return !Number.isNaN(t) && (since === null || t >= since);
};

export function ratingFor(score: number | null): Scorecard['rating'] {
  if (score === null) return { label: 'Not enough data', tone: 'none' };
  if (score >= 85) return { label: 'Excellent', tone: 'good' };
  if (score >= 70) return { label: 'Good', tone: 'ok' };
  if (score >= 50) return { label: 'Needs attention', tone: 'warn' };
  return { label: 'Low', tone: 'bad' };
}

interface Inputs {
  employeeId: string;       // normalised
  ticketIds: string[];      // every internal id for this person
  tickets: Ticket[];        // ALL tickets (needed for repeat detection)
  attendance: AttendanceRecord[];
  visitLogs: VisitLog[];
  period: Period;
  now?: number;
}

export function computeScorecard(inp: Inputs): Scorecard {
  const now = inp.now ?? Date.now();
  const since = inp.period === 'all' ? null : now - Number(inp.period) * DAY;
  const norm = (s: string | undefined) => (s ?? '').trim().toUpperCase();

  const mine = inp.tickets.filter(t => t.assignedTechnicianId && inp.ticketIds.includes(t.assignedTechnicianId));
  const resolved = mine.filter(t => DONE.has(t.status) && inPeriod(t.updatedAt, since));
  const pendingSpares = mine.filter(t => t.status === 'Pending Spares').length;
  // Cases waiting on spares are an external delay — excluded from technician-controlled completion.
  const openControllable = mine.filter(t => !DONE.has(t.status) && t.status !== 'Pending Spares').length;

  const att = inp.attendance.filter(a => norm(a.employeeId) === inp.employeeId && inPeriod(a.date, since));
  const attDenom = att.filter(a => a.status !== 'On Leave');
  const attPoints = attDenom.reduce((n, a) => n + (a.status === 'Present' ? 1 : a.status === 'Half-Day' ? 0.5 : 0), 0);
  const presentDays = att.filter(a => a.status === 'Present' || a.status === 'Half-Day').length;

  const visits = inp.visitLogs.filter(v => norm(v.employeeId) === inp.employeeId && inPeriod(v.visitDate, since));
  const firstByTicket = new Map<string, VisitLog>();
  [...visits]
    .sort((a, b) => `${a.visitDate} ${a.checkInTime ?? ''}`.localeCompare(`${b.visitDate} ${b.checkInTime ?? ''}`))
    .forEach(v => { if (!firstByTicket.has(v.ticketId)) firstByTicket.set(v.ticketId, v); });
  const ftfTotal = firstByTicket.size;
  const ftfOk = Array.from(firstByTicket.values()).filter(v => v.outcome === 'Resolved').length;

  // Repeat breakdown: same vehicle raised a new ticket within 30 days of this one being resolved.
  const repeats = resolved.filter(t => {
    if (!t.vehicleNumber) return false;
    const closedAt = new Date(t.updatedAt).getTime();
    return inp.tickets.some(o =>
      o.id !== t.id && o.vehicleNumber === t.vehicleNumber &&
      new Date(o.createdAt).getTime() > closedAt &&
      new Date(o.createdAt).getTime() <= closedAt + REPEAT_WINDOW_DAYS * DAY);
  }).length;

  const completionDenom = resolved.length + openControllable;

  const metrics: Metric[] = [
    {
      key: 'attendance', label: 'Attendance',
      score: attDenom.length ? Math.round((attPoints / attDenom.length) * 100) : null,
      display: attDenom.length ? `${Math.round((attPoints / attDenom.length) * 100)}%` : 'Data Unavailable',
      detail: attDenom.length
        ? `${attPoints} of ${attDenom.length} marked days (half-day = 0.5, leave excluded)`
        : 'No attendance records in this period',
    },
    {
      key: 'completion', label: 'Case completion',
      score: completionDenom ? Math.round((resolved.length / completionDenom) * 100) : null,
      display: completionDenom ? `${Math.round((resolved.length / completionDenom) * 100)}%` : 'Data Unavailable',
      detail: completionDenom
        ? `${resolved.length} resolved vs ${openControllable} still open (${pendingSpares} waiting on spares excluded)`
        : 'No resolved or open cases assigned',
    },
    {
      key: 'firstTimeFix', label: 'First-time fix',
      score: ftfTotal ? Math.round((ftfOk / ftfTotal) * 100) : null,
      display: ftfTotal ? `${Math.round((ftfOk / ftfTotal) * 100)}%` : 'Data Unavailable',
      detail: ftfTotal
        ? `${ftfOk} of ${ftfTotal} tickets resolved on the first logged visit`
        : 'No visit outcomes logged in this period',
    },
    {
      key: 'repeatFree', label: 'Repeat-free repairs',
      score: resolved.length ? Math.round(((resolved.length - repeats) / resolved.length) * 100) : null,
      display: resolved.length ? `${Math.round(((resolved.length - repeats) / resolved.length) * 100)}%` : 'Data Unavailable',
      detail: resolved.length
        ? `${repeats} of ${resolved.length} resolved vehicles had a new ticket within ${REPEAT_WINDOW_DAYS} days`
        : 'No resolved cases to check',
    },
  ];

  const scored = metrics.filter(m => m.score !== null);
  const wTotal = scored.reduce((n, m) => n + SCORE_WEIGHTS[m.key], 0);
  const overall = wTotal ? Math.round(scored.reduce((n, m) => n + (m.score as number) * SCORE_WEIGHTS[m.key], 0) / wTotal) : null;

  const ages = resolved
    .map(t => new Date(t.updatedAt).getTime() - new Date(t.createdAt).getTime())
    .filter(ms => ms >= 0);

  return {
    metrics, overall, scoredCount: scored.length, rating: ratingFor(overall),
    info: {
      resolved: resolved.length, openControllable, pendingSpares, presentDays,
      casesPerWorkingDay: presentDays ? Math.round((resolved.length / presentDays) * 10) / 10 : null,
      avgTicketAgeHours: ages.length ? Math.round(ages.reduce((a, b) => a + b, 0) / ages.length / 3_600_000) : null,
      visitsLogged: visits.length,
    },
  };
}
