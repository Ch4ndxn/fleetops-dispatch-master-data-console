/**
 * Parses the vendor's "Exclusive Spare Inventory Dashboard" workbook into a
 * city-wise snapshot. Pure function over already-read sheets so it can be tested
 * without a browser. Nothing is estimated: every figure is a cell in the file, and
 * the totals are cross-checked against the vendor's own Dashboard sheet.
 */
export type Cell = string | number | boolean | Date | null | undefined;
export interface SheetData { sheet: string; data: Cell[][] }

export interface CityStock { required: number; inHand: number; inTransit: number; toAcquire: number; refill: number }
export interface PartRow {
  code: string; name: string; category: string; uom: string; rate: number; delhivery: boolean;
  byCity: Record<string, CityStock>;
}
export interface CitySummary {
  city: string; vehicles: number; required: number; toAcquire: number; inTransit: number; inHand: number;
  consumed: number; inHandValue: number; low: number; out: number; refillLines: number; refillQty: number;
}
export interface Snapshot {
  fileName: string; uploadedAt: string;
  cities: string[]; parts: PartRow[]; summary: CitySummary[];
  warnings: string[];
}

const num = (v: Cell) => (typeof v === 'number' && Number.isFinite(v) ? v : 0);
const str = (v: Cell) => (v === null || v === undefined ? '' : String(v).replace(/\s+/g, ' ').trim());
const get = (sheets: SheetData[], name: string) => sheets.find(s => s.sheet === name)?.data;

/** Header row = the first row whose first cell is "Part Code". */
function partTable(rows: Cell[][] | undefined, label: string, warnings: string[]) {
  if (!rows) { warnings.push(`Sheet "${label}" is missing.`); return null; }
  const h = rows.findIndex(r => str(r[0]) === 'Part Code');
  if (h < 0) { warnings.push(`Sheet "${label}" has no "Part Code" header.`); return null; }
  return { header: rows[h].map(str), body: rows.slice(h + 1).filter(r => /^[A-Z]{2,}-/.test(str(r[0]))) };
}

/** City columns sit between "Delhivery List" and the first total/summary column. */
const STOP = /^(total|in transit|billing|refill value|in-hand value|part|description)/i;
function cityColumns(header: string[]) {
  const cols: { city: string; idx: number }[] = [];
  for (let i = 3; i < header.length; i++) {
    if (!header[i] || STOP.test(header[i])) break;
    cols.push({ city: header[i], idx: i });
  }
  return cols;
}

export function parseVendorWorkbook(sheets: SheetData[], fileName: string): Snapshot {
  const warnings: string[] = [];
  const master = partTable(get(sheets, 'Part_Master'), 'Part_Master', warnings);
  if (!master) throw new Error(warnings.join(' ') || 'This does not look like the vendor inventory workbook.');

  const mi = (name: string) => master.header.findIndex(h => h.toLowerCase().startsWith(name.toLowerCase()));
  const iName = mi('Description'), iCat = mi('Category'), iUom = mi('UoM'), iFlag = mi('Delhivery List'), iRate = mi('Billing Rate');

  const parts = new Map<string, PartRow>();
  for (const r of master.body) {
    const code = str(r[0]);
    parts.set(code, {
      code, name: str(r[iName]), category: str(r[iCat]), uom: str(r[iUom]) || 'Number',
      rate: num(r[iRate]), delhivery: str(r[iFlag]).toLowerCase() === 'yes', byCity: {},
    });
  }

  const cities: string[] = [];
  const layers: { sheet: string; key: keyof CityStock }[] = [
    { sheet: 'City_Requirement', key: 'required' },
    { sheet: 'City_Inventory', key: 'inHand' },
    { sheet: 'Calc_Transit', key: 'inTransit' },
    { sheet: 'Stock_To_Acquire', key: 'toAcquire' },
    { sheet: 'Refill_Plan', key: 'refill' },
  ];
  for (const { sheet, key } of layers) {
    const t = partTable(get(sheets, sheet), sheet, warnings);
    if (!t) continue;
    for (const { city, idx } of cityColumns(t.header)) {
      if (!cities.includes(city)) cities.push(city);
      for (const r of t.body) {
        const p = parts.get(str(r[0]));
        if (!p) continue;
        const cs = (p.byCity[city] ??= { required: 0, inHand: 0, inTransit: 0, toAcquire: 0, refill: 0 });
        cs[key] = num(r[idx]);
      }
    }
  }

  // Vendor's own city summary (Dashboard sheet)
  const summary: CitySummary[] = [];
  const dash = get(sheets, 'Dashboard') ?? [];
  const sh = dash.findIndex(r => str(r.find(c => str(c) !== '')) === 'City' && r.some(c => str(c) === 'Vehicles'));
  if (sh >= 0) {
    const first = dash[sh].findIndex(c => str(c) === 'City');
    const col = (n: string) => dash[sh].findIndex((c, i) => i >= first && str(c).toLowerCase().startsWith(n.toLowerCase()));
    const ix = {
      vehicles: col('Vehicles'), required: col('Required'), toAcquire: col('To Acquire'), inTransit: col('In Transit'),
      inHand: col('In-Hand'), consumed: col('Consumed'), inHandValue: col('In-Hand Value'), low: col('Low'),
      out: col('Out'), refillLines: col('Refill Lines'), refillQty: col('Refill Qty'),
    };
    for (const r of dash.slice(sh + 1)) {
      const city = str(r[first]);
      if (!city) continue;
      if (/^total$/i.test(city)) break;
      summary.push({
        city, vehicles: num(r[ix.vehicles]), required: num(r[ix.required]), toAcquire: num(r[ix.toAcquire]),
        inTransit: num(r[ix.inTransit]), inHand: num(r[ix.inHand]), consumed: num(r[ix.consumed]),
        inHandValue: num(r[ix.inHandValue]), low: num(r[ix.low]), out: num(r[ix.out]),
        refillLines: num(r[ix.refillLines]), refillQty: num(r[ix.refillQty]),
      });
    }
  } else warnings.push('Dashboard city summary not found; city totals are calculated from parts.');

  // Cross-check parsed part data against the vendor's own summary
  const sum = (k: keyof CityStock) => Array.from(parts.values()).reduce((n, p) => n + Object.values(p.byCity).reduce((m, c) => m + c[k], 0), 0);
  const sumS = (k: keyof CitySummary) => summary.reduce((n, s) => n + (s[k] as number), 0);
  const check = (label: string, mine: number, theirs: number) => {
    if (summary.length && Math.abs(mine - theirs) > 0.5) warnings.push(`${label}: parts add up to ${Math.round(mine)} but the vendor dashboard says ${Math.round(theirs)}.`);
  };
  check('Required', sum('required'), sumS('required'));
  check('In hand', sum('inHand'), sumS('inHand'));
  check('To acquire', sum('toAcquire'), sumS('toAcquire'));
  check('Refill qty', sum('refill'), sumS('refillQty'));

  return { fileName, uploadedAt: new Date().toISOString(), cities, parts: Array.from(parts.values()), summary, warnings };
}
