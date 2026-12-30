/**
 * Shared helpers for technician monitoring: location freshness, formatting, geometry.
 * Nothing here invents data — missing values stay null and the UI shows "Data Unavailable".
 */

// ── Freshness thresholds (defaults; wire to Remote Configuration in a later phase) ──
export const FRESHNESS_THRESHOLDS_MS = {
  live:    2 * 60_000,   // green  ≤ 2 min
  delayed: 5 * 60_000,   // amber  ≤ 5 min
  stale:  15 * 60_000,   // red    ≤ 15 min, grey beyond
};

/** Gap between two recorded fixes beyond which we do NOT draw a connecting line. */
export const ROUTE_GAP_MS = 10 * 60_000;

/** Default centre geofence radius (metres) used to label "inside centre". */
export const GEOFENCE_RADIUS_M = 200;

export type Freshness = 'live' | 'delayed' | 'stale' | 'offline' | 'none';

export function classifyFreshness(ts: string | null | undefined, now = Date.now()): Freshness {
  if (!ts) return 'none';
  const t = new Date(ts).getTime();
  if (Number.isNaN(t)) return 'none';
  const age = Math.max(0, now - t);
  if (age <= FRESHNESS_THRESHOLDS_MS.live)    return 'live';
  if (age <= FRESHNESS_THRESHOLDS_MS.delayed) return 'delayed';
  if (age <= FRESHNESS_THRESHOLDS_MS.stale)   return 'stale';
  return 'offline';
}

export const FRESHNESS_STYLE: Record<Freshness, { color: string; badge: string; label: string }> = {
  live:    { color: '#16a34a', badge: 'bg-emerald-100 text-emerald-700 border-emerald-200', label: 'Live' },
  delayed: { color: '#d97706', badge: 'bg-amber-100 text-amber-700 border-amber-200',       label: 'Delayed' },
  stale:   { color: '#dc2626', badge: 'bg-rose-100 text-rose-700 border-rose-200',          label: 'Stale' },
  offline: { color: '#64748b', badge: 'bg-slate-100 text-slate-600 border-slate-200',       label: 'Offline' },
  none:    { color: '#94a3b8', badge: 'bg-slate-50 text-slate-500 border-slate-200',        label: 'No location' },
};

export function formatAgo(ts: string | null | undefined, now = Date.now()): string {
  if (!ts) return '—';
  const s = Math.max(0, Math.round((now - new Date(ts).getTime()) / 1000));
  if (s < 60) return `${s} second${s === 1 ? '' : 's'} ago`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m} minute${m === 1 ? '' : 's'} ago`;
  const h = Math.floor(m / 60);
  if (h < 48) return `${h} hour${h === 1 ? '' : 's'} ago`;
  return `${Math.floor(h / 24)} days ago`;
}

function sameDay(a: Date, b: Date) {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

/** "Live — Updated 12 seconds ago", "Stale — Last updated 7 minutes ago", "Offline — Last seen today at 10:45 AM". */
export function describeFreshness(ts: string | null | undefined, now = Date.now()): string {
  const f = classifyFreshness(ts, now);
  if (f === 'none' || !ts) return 'No GPS available';
  if (f === 'live')    return `Live — Updated ${formatAgo(ts, now)}`;
  if (f === 'delayed') return `Delayed — Last updated ${formatAgo(ts, now)}`;
  if (f === 'stale')   return `Stale — Last updated ${formatAgo(ts, now)}`;
  const d = new Date(ts);
  const time = d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  if (sameDay(d, new Date(now))) return `Offline — Last seen today at ${time}`;
  return `Offline — Last seen ${d.toLocaleDateString([], { day: 'numeric', month: 'short' })} at ${time}`;
}

export function formatDateTime(ts: string | null | undefined): string {
  if (!ts) return '—';
  const d = new Date(ts);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleString([], { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
}

// ── Geometry ────────────────────────────────────────────────────
export function haversineM(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const R = 6371000;
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a = Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(a));
}

export function formatDistance(m: number): string {
  return m < 1000 ? `${Math.round(m)} m` : `${(m / 1000).toFixed(1)} km`;
}

// ── Route segmentation (never bridges gaps) ─────────────────────
export interface HistoryPoint { segment?: number; lat: number; lng: number; accuracy: number | null; recorded_at: string }

export interface RouteSummary {
  segments: [number, number][][];
  gaps: { from: string; to: string; ms: number }[];
  distanceM: number;
  points: number;
  first: string | null;
  last: string | null;
}

/** Splits points (ascending by time) into segments wherever the gap exceeds ROUTE_GAP_MS. */
export function summariseRoute(points: HistoryPoint[]): RouteSummary {
  const segments: [number, number][][] = [];
  const gaps: RouteSummary['gaps'] = [];
  let distanceM = 0;
  let cur: [number, number][] = [];
  let prev: HistoryPoint | null = null;

  for (const p of points) {
    if (prev) {
      const dt = new Date(p.recorded_at).getTime() - new Date(prev.recorded_at).getTime();
      if (dt > ROUTE_GAP_MS || p.segment !== prev.segment) {
        if (cur.length) segments.push(cur);
        cur = [];
        gaps.push({ from: prev.recorded_at, to: p.recorded_at, ms: dt });
      } else {
        distanceM += haversineM(prev.lat, prev.lng, p.lat, p.lng);
      }
    }
    cur.push([p.lat, p.lng]);
    prev = p;
  }
  if (cur.length) segments.push(cur);

  return {
    segments, gaps, distanceM,
    points: points.length,
    first: points[0]?.recorded_at ?? null,
    last: points[points.length - 1]?.recorded_at ?? null,
  };
}

// ── Technician de-duplication ───────────────────────────────────
export const normEid = (e: string | null | undefined) => (e ?? '').trim().toUpperCase();

/**
 * Collapses technician records that share an employee ID (ignoring case/whitespace)
 * into one entry — the most recently updated — and remembers every internal id so
 * tickets assigned to any duplicate are still attributed to the person.
 */
export function dedupeTechnicians<T extends { id: string; employeeId: string; updatedAt?: string }>(list: T[]) {
  const byEid = new Map<string, { tech: T; ids: string[] }>();
  for (const t of list) {
    const key = normEid(t.employeeId);
    if (!key) continue;
    const cur = byEid.get(key);
    if (!cur) { byEid.set(key, { tech: t, ids: [t.id] }); continue; }
    cur.ids.push(t.id);
    if ((t.updatedAt ?? '') > (cur.tech.updatedAt ?? '')) cur.tech = t;
  }
  return Array.from(byEid.values()).map(v => ({ tech: v.tech, ids: v.ids }));
}

