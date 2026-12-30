/**
 * Pure inventory calculations. "Required" is derived from real open tickets
 * (Ticket.affectedSpare); nothing is estimated or invented.
 */
import { Ticket } from '../../types';

export interface Part {
  id: string; sku: string; name: string; category: string | null; oem: string | null; unit: string;
  on_hand: number; min_stock: number; reorder_qty: number; location: string | null; notes: string | null;
  updated_at: string;
}

export type StockStatus = 'out' | 'refill' | 'low' | 'ok';

const CLOSED = new Set(['Resolved', 'Closed']);
const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, '');

/** A ticket's affectedSpare may list several spares ("controller, fuse"). */
export function splitSpares(text: string | undefined): string[] {
  return (text ?? '').split(/[,;\n]+/).map(s => s.trim()).filter(Boolean);
}

export function matches(part: Part, spareText: string): boolean {
  const s = norm(spareText);
  if (s.length < 3) return false;
  const n = norm(part.name), k = norm(part.sku);
  return s === n || s === k || (n.length >= 4 && (s.includes(n) || n.includes(s)));
}

export interface Demand { part: Part; tickets: Ticket[] }

export function computeDemand(parts: Part[], tickets: Ticket[]) {
  const open = tickets.filter(t => !CLOSED.has(t.status) && t.affectedSpare?.trim());
  const byPart = new Map<string, Ticket[]>();
  const unmatched = new Map<string, Ticket[]>();
  for (const t of open) {
    for (const spare of splitSpares(t.affectedSpare)) {
      const hit = parts.find(p => matches(p, spare));
      if (hit) {
        const arr = byPart.get(hit.id) ?? [];
        if (!arr.includes(t)) arr.push(t);
        byPart.set(hit.id, arr);
      } else {
        const key = spare.toLowerCase();
        const arr = unmatched.get(key) ?? [];
        arr.push(t);
        unmatched.set(key, arr);
      }
    }
  }
  return { byPart, unmatched };
}

export interface Row {
  part: Part;
  required: number;          // open tickets that need this part
  tickets: Ticket[];
  shortfall: number;         // required beyond what is on hand
  status: StockStatus;
  suggestOrder: number;      // quantity to buy to get back to target
}

export function buildRows(parts: Part[], byPart: Map<string, Ticket[]>): Row[] {
  return parts.map(part => {
    const tickets = byPart.get(part.id) ?? [];
    const required = tickets.length;
    const shortfall = Math.max(0, required - part.on_hand);
    const status: StockStatus =
      part.on_hand === 0 ? 'out'
      : shortfall > 0 || part.on_hand <= part.min_stock ? 'refill'
      : part.min_stock > 0 && part.on_hand <= Math.ceil(part.min_stock * 1.25) ? 'low'
      : 'ok';
    // Target = whichever is higher: the minimum level or what open tickets need.
    const need = Math.max(part.min_stock, required) - part.on_hand;
    const suggestOrder = need <= 0 ? 0
      : part.reorder_qty > 0 ? Math.ceil(need / part.reorder_qty) * part.reorder_qty : need;
    return { part, required, tickets, shortfall, status, suggestOrder };
  });
}

// ── CSV helpers (no dependency) ─────────────────────────────────
export function parseCsv(text: string): string[][] {
  const rows: string[][] = []; let row: string[] = []; let cell = ''; let q = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"' && text[i + 1] === '"') { cell += '"'; i++; }
      else if (c === '"') q = false; else cell += c;
    } else if (c === '"') q = true;
    else if (c === ',') { row.push(cell); cell = ''; }
    else if (c === '\n' || c === '\r') { if (c === '\r' && text[i + 1] === '\n') i++; row.push(cell); rows.push(row); row = []; cell = ''; }
    else cell += c;
  }
  if (cell || row.length) { row.push(cell); rows.push(row); }
  return rows.filter(r => r.some(c => c.trim()));
}

export const toCsv = (rows: (string | number)[][]) =>
  rows.map(r => r.map(v => { const s = String(v ?? ''); return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s; }).join(',')).join('\n');
