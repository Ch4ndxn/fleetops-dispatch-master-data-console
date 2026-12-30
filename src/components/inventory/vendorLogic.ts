import { Ticket } from '../../types';
import { findPoc } from '../dcpoc/DcPocPopup';
import { CityStock, PartRow, Snapshot } from './vendorParse';

export type Status = 'refill' | 'out' | 'ok' | 'inactive';

/** Centre / DC-POC city names → the vendor's city names (only used if the vendor has that city). */
const ALIAS: Record<string, string> = {
  delhi: 'Delhi NCR', gurgaon: 'Delhi NCR', gurugram: 'Delhi NCR', noida: 'Delhi NCR', ghaziabad: 'Delhi NCR',
  faridabad: 'Delhi NCR', palwal: 'Delhi NCR', ncr: 'Delhi NCR',
  bangalore: 'Bangalore', bengaluru: 'Bangalore', devanahalli: 'Bangalore',
  mumbai: 'Mumbai', thane: 'Mumbai', jasai: 'Mumbai',
  hyderabad: 'Hyderabad', hyd: 'Hyderabad', medchal: 'Hyderabad',
  ahmedabad: 'Ahmedabad', kalol: 'Ahmedabad', gandhinagar: 'Ahmedabad',
  goa: 'Goa', canacona: 'Goa',
  chandigarh: 'Tri-city (Punjab)', mohali: 'Tri-city (Punjab)', panchkula: 'Tri-city (Punjab)', zirakpur: 'Tri-city (Punjab)',
  pune: 'Pune', chennai: 'Chennai', jaipur: 'Jaipur', raipur: 'Raipur', surat: 'Surat', guntur: 'Guntur', varanasi: 'Varanasi',
};

export function vendorCityFor(centerName: string, cities: string[]): string | null {
  const tries = [findPoc(centerName)?.city, centerName.split(/[_\s]/)[0]];
  for (const t of tries) {
    const key = (t ?? '').trim().toLowerCase();
    const hit = ALIAS[key] ?? cities.find(c => c.toLowerCase() === key);
    if (hit && cities.includes(hit)) return hit;
  }
  return null;
}

export const ZERO: CityStock = { required: 0, inHand: 0, inTransit: 0, toAcquire: 0, refill: 0 };

export function statusOf(c: CityStock): Status {
  if (c.refill > 0) return 'refill';
  if (c.inHand <= 0 && c.required > 0) return 'out';
  if (c.required === 0 && c.inHand === 0 && c.inTransit === 0 && c.toAcquire === 0) return 'inactive';
  return 'ok';
}

export interface ViewRow { part: PartRow; stock: CityStock; status: Status; refillValue: number }

/** Totals for the chosen city, or across all cities when `city` is empty. */
export function buildView(snap: Snapshot, city: string): ViewRow[] {
  return snap.parts.map(part => {
    const stock = city
      ? { ...ZERO, ...(part.byCity[city] ?? {}) }
      : Object.values(part.byCity).reduce<CityStock>((a, c) => ({
          required: a.required + c.required, inHand: a.inHand + c.inHand, inTransit: a.inTransit + c.inTransit,
          toAcquire: a.toAcquire + c.toAcquire, refill: a.refill + c.refill,
        }), { ...ZERO });
    return { part, stock, status: statusOf(stock), refillValue: stock.refill * part.rate };
  });
}

// ── Open tickets vs stock ────────────────────────────────────────
const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, '');
export const splitSpares = (t?: string) => (t ?? '').split(/[,;\n]+/).map(s => s.trim()).filter(Boolean);
const CLOSED = new Set(['Resolved', 'Closed']);

export interface TicketNeed {
  ticket: Ticket; spare: string; city: string | null;
  matched: { part: PartRow; here: number; elsewhere: { city: string; qty: number }[] }[];
  verdict: 'here' | 'elsewhere' | 'none' | 'nomatch';
}

export function ticketNeeds(snap: Snapshot, tickets: Ticket[]): TicketNeed[] {
  const out: TicketNeed[] = [];
  for (const t of tickets) {
    if (CLOSED.has(t.status)) continue;
    for (const spare of splitSpares(t.affectedSpare)) {
      const s = norm(spare);
      if (s.length < 3) continue;
      const city = vendorCityFor(t.centerName, snap.cities);
      const matched = snap.parts
        .filter(p => { const n = norm(p.name); return n === s || (s.length >= 4 && n.includes(s)) || (n.length >= 4 && s.includes(n)); })
        .slice(0, 4)
        .map(part => ({
          part,
          here: city ? part.byCity[city]?.inHand ?? 0 : 0,
          elsewhere: Object.entries(part.byCity).filter(([c, v]) => c !== city && v.inHand > 0)
            .sort((a, b) => b[1].inHand - a[1].inHand).slice(0, 3).map(([c, v]) => ({ city: c, qty: v.inHand })),
        }));
      const verdict: TicketNeed['verdict'] =
        matched.length === 0 ? 'nomatch'
        : matched.some(m => m.here > 0) ? 'here'
        : matched.some(m => m.elsewhere.length) ? 'elsewhere' : 'none';
      out.push({ ticket: t, spare, city, matched, verdict });
    }
  }
  return out;
}

export function csvEscape(v: string | number) { const s = String(v ?? ''); return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s; }
