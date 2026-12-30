import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Download, Plus, Search, Upload, X } from 'lucide-react';
import { supabase } from '../../lib/supabase';
import { getTickets } from '../../services/storage';
import { Part, Row, buildRows, computeDemand, parseCsv, toCsv } from './inventoryLogic';

type Filter = 'all' | 'refill' | 'required' | 'out';
type StockMode = 'Received' | 'Issued' | 'Adjustment';

interface Movement { id: number; delta: number; balance: number; reason: string; note: string | null; ref: string | null; created_at: string }

const STATUS = {
  out:    { label: 'Out of stock', cls: 'bg-rose-100 text-rose-700 border-rose-200' },
  refill: { label: 'Refill',       cls: 'bg-amber-100 text-amber-700 border-amber-200' },
  low:    { label: 'Getting low',  cls: 'bg-yellow-50 text-yellow-700 border-yellow-200' },
  ok:     { label: 'OK',           cls: 'bg-emerald-100 text-emerald-700 border-emerald-200' },
} as const;

const EMPTY: Partial<Part> = { sku: '', name: '', category: '', oem: '', unit: 'pcs', on_hand: 0, min_stock: 0, reorder_qty: 0, location: '', notes: '' };
const download = (name: string, text: string) => {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
  a.download = name; a.click(); URL.revokeObjectURL(a.href);
};

export const InventoryPage: React.FC = () => {
  const [parts, setParts] = useState<Part[]>([]);
  const [state, setState] = useState<'loading' | 'ok' | 'setup' | 'error' | 'nodb'>('loading');
  const [errMsg, setErrMsg] = useState('');
  const [filter, setFilter] = useState<Filter>('all');
  const [q, setQ] = useState('');
  const [openId, setOpenId] = useState<string | null>(null);
  const [moves, setMoves] = useState<Movement[]>([]);
  const [form, setForm] = useState<Partial<Part> | null>(null);
  const [stock, setStock] = useState<{ part: Part; mode: StockMode; qty: string; note: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState('');
  const fileRef = useRef<HTMLInputElement>(null);

  const say = (m: string) => { setToast(m); setTimeout(() => setToast(''), 4000); };

  const load = useCallback(async () => {
    if (!supabase) { setState('nodb'); return; }
    const { data, error } = await supabase.from('spare_parts').select('*').order('name');
    if (error) {
      setErrMsg(error.message);
      setState(/does not exist|schema cache|relation/i.test(error.message) ? 'setup' : 'error');
      return;
    }
    setParts((data ?? []) as Part[]); setState('ok');
  }, []);
  useEffect(() => { void load(); }, [load]);

  const tickets = useMemo(() => getTickets(), []);
  const { byPart, unmatched } = useMemo(() => computeDemand(parts, tickets), [parts, tickets]);
  const rows = useMemo(() => buildRows(parts, byPart), [parts, byPart]);

  const shown = rows.filter(r => {
    if (filter === 'refill' && !(r.status === 'refill' || r.status === 'out')) return false;
    if (filter === 'required' && r.required === 0) return false;
    if (filter === 'out' && r.status !== 'out') return false;
    const s = q.trim().toLowerCase();
    return !s || [r.part.name, r.part.sku, r.part.category ?? '', r.part.oem ?? ''].some(v => v.toLowerCase().includes(s));
  });

  const kpi = {
    total: rows.length,
    refill: rows.filter(r => r.status === 'refill' || r.status === 'out').length,
    out: rows.filter(r => r.status === 'out').length,
    required: rows.filter(r => r.required > 0).length,
  };

  // ── actions ───────────────────────────────────────────────────
  const savePart = async () => {
    if (!supabase || !form) return;
    const sku = (form.sku ?? '').trim(), name = (form.name ?? '').trim();
    if (!sku || !name) { say('SKU and part name are required.'); return; }
    setBusy(true);
    const base = {
      sku, name, category: form.category || null, oem: form.oem || null, unit: form.unit || 'pcs',
      min_stock: Number(form.min_stock) || 0, reorder_qty: Number(form.reorder_qty) || 0,
      location: form.location || null, notes: form.notes || null, updated_at: new Date().toISOString(),
    };
    const res = form.id
      ? await supabase.from('spare_parts').update(base).eq('id', form.id)
      : await supabase.from('spare_parts').insert({ ...base, id: crypto.randomUUID(), on_hand: Math.max(0, Number(form.on_hand) || 0) });
    setBusy(false);
    if (res.error) { say(/duplicate|unique/i.test(res.error.message) ? `SKU "${sku}" already exists.` : res.error.message); return; }
    setForm(null); say('Part saved.'); void load();
  };

  const applyStock = async () => {
    if (!supabase || !stock) return;
    const n = Number(stock.qty);
    if (!Number.isFinite(n) || (stock.mode !== 'Adjustment' && n <= 0)) { say('Enter a valid quantity.'); return; }
    const delta = stock.mode === 'Received' ? n : stock.mode === 'Issued' ? -n : n - stock.part.on_hand;
    if (delta === 0) { say('No change in quantity.'); return; }
    setBusy(true);
    const { error } = await supabase.rpc('adjust_spare_stock', {
      p_part_id: stock.part.id, p_delta: delta, p_reason: stock.mode, p_note: stock.note || null, p_ref: null,
    });
    setBusy(false);
    if (error) { say(error.message); return; }
    setStock(null); say('Stock updated.'); void load();
    if (openId === stock.part.id) void loadMoves(stock.part.id);
  };

  const loadMoves = async (id: string) => {
    if (!supabase) return;
    const { data } = await supabase.from('spare_movements').select('*').eq('part_id', id).order('created_at', { ascending: false }).limit(30);
    setMoves((data ?? []) as Movement[]);
  };
  const toggle = (id: string) => { if (openId === id) { setOpenId(null); return; } setOpenId(id); setMoves([]); void loadMoves(id); };

  const importCsv = async (file: File) => {
    if (!supabase) return;
    const grid = parseCsv(await file.text());
    if (grid.length < 2) { say('The file has no data rows.'); return; }
    const head = grid[0].map(h => h.trim().toLowerCase().replace(/[\s-]+/g, '_'));
    const col = (r: string[], k: string) => (r[head.indexOf(k)] ?? '').trim();
    if (head.indexOf('sku') < 0 || head.indexOf('name') < 0) { say('CSV needs at least "sku" and "name" columns.'); return; }
    const existing = new Map(parts.map(p => [p.sku.toLowerCase(), p]));
    let added = 0, updated = 0, skipped = 0;
    setBusy(true);
    for (const r of grid.slice(1)) {
      const sku = col(r, 'sku'), name = col(r, 'name');
      if (!sku || !name) { skipped++; continue; }
      const common = {
        sku, name, category: col(r, 'category') || null, oem: col(r, 'oem') || null, unit: col(r, 'unit') || 'pcs',
        min_stock: Math.max(0, parseInt(col(r, 'min_stock')) || 0), reorder_qty: Math.max(0, parseInt(col(r, 'reorder_qty')) || 0),
        location: col(r, 'location') || null, updated_at: new Date().toISOString(),
      };
      const hit = existing.get(sku.toLowerCase());
      // Existing parts keep their live stock count — only master details change.
      const { error } = hit
        ? await supabase.from('spare_parts').update(common).eq('id', hit.id)
        : await supabase.from('spare_parts').insert({ ...common, id: crypto.randomUUID(), on_hand: Math.max(0, parseInt(col(r, 'on_hand')) || 0) });
      if (error) skipped++; else if (hit) updated++; else added++;
    }
    setBusy(false); say(`Import done: ${added} added, ${updated} updated, ${skipped} skipped.`); void load();
  };

  const exportRefill = () => {
    const list = rows.filter(r => r.suggestOrder > 0);
    if (!list.length) { say('Nothing needs refilling right now.'); return; }
    download('refill-list.csv', toCsv([
      ['SKU', 'Part', 'Category', 'OEM', 'On hand', 'Minimum', 'Needed by open tickets', 'Suggested order qty'],
      ...list.map(r => [r.part.sku, r.part.name, r.part.category ?? '', r.part.oem ?? '', r.part.on_hand, r.part.min_stock, r.required, r.suggestOrder]),
    ]));
  };

  // ── render ────────────────────────────────────────────────────
  if (state === 'loading') return <div className="h-40 rounded-2xl bg-slate-100 animate-pulse" />;
  if (state === 'nodb') return <Notice title="Database not configured" text="Inventory is stored in Supabase, which isn't connected in this build." />;
  if (state === 'setup') return (
    <Notice title="Inventory needs a one-time database setup"
      text="Run supabase/spare_inventory.sql in the Supabase SQL Editor (it only adds new tables and one function), then reload this page. It does not touch any existing data." />
  );
  if (state === 'error') return <Notice title="Could not load inventory" text={errMsg} />;

  const input = 'w-full border border-slate-300 rounded-lg px-2.5 py-1.5 text-sm bg-white';
  const lbl = 'text-[10px] font-bold uppercase tracking-wider text-slate-400';

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Spare Inventory</h1>
          <p className="text-xs text-slate-500">Parts in stock, parts open tickets need, and what to refill</p>
        </div>
        <div className="ml-auto flex flex-wrap gap-2">
          <input ref={fileRef} type="file" accept=".csv,text/csv" className="hidden"
            onChange={e => { const f = e.target.files?.[0]; if (f) void importCsv(f); e.target.value = ''; }} />
          <button onClick={() => fileRef.current?.click()} disabled={busy} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg border border-slate-300 bg-white hover:bg-slate-50"><Upload size={14} /> Import CSV</button>
          <button onClick={exportRefill} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg border border-slate-300 bg-white hover:bg-slate-50"><Download size={14} /> Refill list</button>
          <button onClick={() => setForm({ ...EMPTY })} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg bg-blue-600 text-white hover:bg-blue-700"><Plus size={14} /> Add part</button>
        </div>
      </div>

      <div className="grid grid-cols-2 md:grid-cols-4 gap-2">
        {([['all', 'Parts tracked', kpi.total, 'bg-slate-50 text-slate-700 border-slate-200'],
           ['refill', 'Need refill', kpi.refill, 'bg-amber-50 text-amber-700 border-amber-200'],
           ['out', 'Out of stock', kpi.out, 'bg-rose-50 text-rose-700 border-rose-200'],
           ['required', 'Needed by open tickets', kpi.required, 'bg-blue-50 text-blue-700 border-blue-200']] as [Filter, string, number, string][]).map(([f, l, n, c]) => (
          <button key={f} onClick={() => setFilter(filter === f ? 'all' : f)} className={`rounded-xl border px-3 py-2 text-left ${c} ${filter === f ? 'ring-2 ring-blue-500' : ''}`}>
            <div className="text-[10px] font-bold uppercase tracking-wider opacity-70">{l}</div>
            <div className="text-xl font-bold">{n}</div>
          </button>
        ))}
      </div>

      <div className="relative max-w-sm">
        <Search size={14} className="absolute left-2.5 top-2.5 text-slate-400" />
        <input value={q} onChange={e => setQ(e.target.value)} placeholder="Search part, SKU, category or OEM" className="pl-8 pr-3 py-2 text-sm border border-slate-300 rounded-lg w-full bg-white" />
      </div>

      {parts.length === 0 ? (
        <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 py-12 text-center">
          <div className="text-sm font-semibold text-slate-600">No parts yet</div>
          <p className="text-xs text-slate-400 mt-1 max-w-md mx-auto">Add parts one by one, or import a CSV with columns: sku, name, category, oem, unit, on_hand, min_stock, reorder_qty, location.</p>
        </div>
      ) : (
        <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[640px]">
          <table className="w-full text-sm">
            <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500 z-10">
              <tr>
                <th className="text-left px-3 py-2">Part</th><th className="text-left px-3 py-2">Status</th>
                <th className="text-right px-3 py-2">On hand</th><th className="text-right px-3 py-2">Min</th>
                <th className="text-right px-3 py-2">Needed by tickets</th><th className="text-right px-3 py-2">Order qty</th>
                <th className="px-3 py-2" />
              </tr>
            </thead>
            <tbody>
              {shown.length === 0 && <tr><td colSpan={7} className="text-center text-slate-400 py-8">No parts match this filter.</td></tr>}
              {shown.map((r: Row) => (
                <React.Fragment key={r.part.id}>
                  <tr className="border-t border-slate-100 hover:bg-slate-50 cursor-pointer" onClick={() => toggle(r.part.id)}>
                    <td className="px-3 py-2"><div className="font-medium text-slate-900">{r.part.name}</div>
                      <div className="text-xs text-slate-400">{r.part.sku}{r.part.category ? ` · ${r.part.category}` : ''}{r.part.oem ? ` · ${r.part.oem}` : ''}</div></td>
                    <td className="px-3 py-2"><span className={`text-[11px] font-semibold px-2 py-0.5 rounded-full border ${STATUS[r.status].cls}`}>{STATUS[r.status].label}</span></td>
                    <td className="px-3 py-2 text-right font-semibold">{r.part.on_hand} <span className="text-xs text-slate-400 font-normal">{r.part.unit}</span></td>
                    <td className="px-3 py-2 text-right text-slate-500">{r.part.min_stock}</td>
                    <td className="px-3 py-2 text-right">{r.required > 0 ? <span className={r.shortfall > 0 ? 'text-rose-600 font-semibold' : ''}>{r.required}{r.shortfall > 0 ? ` (short ${r.shortfall})` : ''}</span> : <span className="text-slate-300">0</span>}</td>
                    <td className="px-3 py-2 text-right font-semibold">{r.suggestOrder > 0 ? r.suggestOrder : <span className="text-slate-300 font-normal">—</span>}</td>
                    <td className="px-3 py-2 text-right whitespace-nowrap" onClick={e => e.stopPropagation()}>
                      <button onClick={() => setStock({ part: r.part, mode: 'Received', qty: '', note: '' })} className="text-xs px-2 py-1 rounded border border-slate-300 hover:bg-white mr-1">Stock</button>
                      <button onClick={() => setForm({ ...r.part })} className="text-xs px-2 py-1 rounded border border-slate-300 hover:bg-white">Edit</button>
                    </td>
                  </tr>
                  {openId === r.part.id && (
                    <tr className="bg-slate-50/70"><td colSpan={7} className="px-4 py-3">
                      <div className="grid md:grid-cols-2 gap-4 text-xs">
                        <div>
                          <div className={lbl}>Open tickets needing this part</div>
                          {r.tickets.length === 0 ? <div className="text-slate-400 mt-1">None</div> :
                            <ul className="mt-1 space-y-0.5">{r.tickets.map(t => <li key={t.id}><span className="font-mono">{t.ticketId}</span> · {t.vehicleNumber} · {t.centerName}</li>)}</ul>}
                        </div>
                        <div>
                          <div className={lbl}>Recent stock movements</div>
                          {moves.length === 0 ? <div className="text-slate-400 mt-1">None recorded</div> :
                            <ul className="mt-1 space-y-0.5">{moves.map(m => (
                              <li key={m.id}><b className={m.delta > 0 ? 'text-emerald-600' : 'text-rose-600'}>{m.delta > 0 ? '+' : ''}{m.delta}</b> {m.reason} → {m.balance}
                                <span className="text-slate-400"> · {new Date(m.created_at).toLocaleString([], { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })}{m.note ? ` · ${m.note}` : ''}</span></li>))}</ul>}
                        </div>
                      </div>
                    </td></tr>
                  )}
                </React.Fragment>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {unmatched.size > 0 && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4">
          <div className="text-sm font-semibold text-amber-800">Required by open tickets but not in your inventory</div>
          <div className="mt-2 flex flex-wrap gap-2">
            {Array.from(unmatched.entries()).map(([name, ts]) => (
              <button key={name} onClick={() => setForm({ ...EMPTY, name: name.replace(/\b\w/g, c => c.toUpperCase()) })}
                className="text-xs px-2.5 py-1 rounded-full bg-white border border-amber-300 text-amber-800 hover:bg-amber-100" title="Add to inventory">
                {name} · {ts.length} ticket{ts.length > 1 ? 's' : ''} +
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Add / edit part */}
      {form && (
        <Modal title={form.id ? 'Edit part' : 'Add part'} onClose={() => setForm(null)}>
          <div className="grid grid-cols-2 gap-3">
            <label className="col-span-1"><span className={lbl}>SKU *</span><input className={input} value={form.sku ?? ''} onChange={e => setForm({ ...form, sku: e.target.value })} /></label>
            <label className="col-span-1"><span className={lbl}>Part name *</span><input className={input} value={form.name ?? ''} onChange={e => setForm({ ...form, name: e.target.value })} /></label>
            <label><span className={lbl}>Category</span><input className={input} value={form.category ?? ''} onChange={e => setForm({ ...form, category: e.target.value })} /></label>
            <label><span className={lbl}>OEM</span><input className={input} value={form.oem ?? ''} onChange={e => setForm({ ...form, oem: e.target.value })} /></label>
            {!form.id && <label><span className={lbl}>Opening stock</span><input type="number" min={0} className={input} value={form.on_hand ?? 0} onChange={e => setForm({ ...form, on_hand: Number(e.target.value) })} /></label>}
            <label><span className={lbl}>Unit</span><input className={input} value={form.unit ?? 'pcs'} onChange={e => setForm({ ...form, unit: e.target.value })} /></label>
            <label><span className={lbl}>Minimum stock</span><input type="number" min={0} className={input} value={form.min_stock ?? 0} onChange={e => setForm({ ...form, min_stock: Number(e.target.value) })} /></label>
            <label><span className={lbl}>Reorder pack size</span><input type="number" min={0} className={input} value={form.reorder_qty ?? 0} onChange={e => setForm({ ...form, reorder_qty: Number(e.target.value) })} /></label>
            <label className="col-span-2"><span className={lbl}>Location</span><input className={input} value={form.location ?? ''} onChange={e => setForm({ ...form, location: e.target.value })} /></label>
          </div>
          {form.id && <p className="text-[11px] text-slate-400 mt-2">To change the count, use the Stock button so the movement is recorded.</p>}
          <div className="flex justify-end gap-2 mt-4">
            <button onClick={() => setForm(null)} className="text-sm px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void savePart()} disabled={busy} className="text-sm px-4 py-1.5 rounded-lg bg-blue-600 text-white disabled:opacity-50">Save</button>
          </div>
        </Modal>
      )}

      {/* Stock change */}
      {stock && (
        <Modal title={`Update stock — ${stock.part.name}`} onClose={() => setStock(null)}>
          <div className="text-xs text-slate-500 mb-3">Currently {stock.part.on_hand} {stock.part.unit} on hand</div>
          <div className="flex gap-1 mb-3">
            {(['Received', 'Issued', 'Adjustment'] as StockMode[]).map(m => (
              <button key={m} onClick={() => setStock({ ...stock, mode: m })}
                className={`flex-1 text-xs py-1.5 rounded-lg border ${stock.mode === m ? 'bg-slate-800 text-white border-slate-800' : 'border-slate-300'}`}>
                {m === 'Adjustment' ? 'Set count' : m === 'Received' ? 'Add stock' : 'Take out'}
              </button>
            ))}
          </div>
          <label className="block"><span className={lbl}>{stock.mode === 'Adjustment' ? 'New count' : 'Quantity'}</span>
            <input type="number" min={0} autoFocus className={input} value={stock.qty} onChange={e => setStock({ ...stock, qty: e.target.value })} /></label>
          <label className="block mt-3"><span className={lbl}>Note (optional)</span>
            <input className={input} value={stock.note} onChange={e => setStock({ ...stock, note: e.target.value })} placeholder="e.g. PO number, ticket, recount" /></label>
          <div className="flex justify-end gap-2 mt-4">
            <button onClick={() => setStock(null)} className="text-sm px-3 py-1.5 rounded-lg border border-slate-300">Cancel</button>
            <button onClick={() => void applyStock()} disabled={busy} className="text-sm px-4 py-1.5 rounded-lg bg-blue-600 text-white disabled:opacity-50">Update</button>
          </div>
        </Modal>
      )}

      {toast && <div className="fixed bottom-5 left-1/2 -translate-x-1/2 bg-slate-900 text-white text-sm px-4 py-2 rounded-lg shadow-lg z-50">{toast}</div>}
    </div>
  );
};

const Notice: React.FC<{ title: string; text: string }> = ({ title, text }) => (
  <div className="rounded-2xl border border-dashed border-slate-300 bg-slate-50 px-6 py-10 text-center max-w-xl">
    <div className="text-sm font-semibold text-slate-700">{title}</div>
    <p className="text-xs text-slate-500 mt-2">{text}</p>
  </div>
);

const Modal: React.FC<{ title: string; onClose: () => void; children: React.ReactNode }> = ({ title, onClose, children }) => (
  <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4" onClick={onClose}>
    <div className="bg-white rounded-2xl p-5 w-full max-w-md shadow-xl max-h-[90vh] overflow-auto" onClick={e => e.stopPropagation()}>
      <div className="flex items-center justify-between mb-3">
        <div className="font-semibold text-slate-900">{title}</div>
        <button onClick={onClose} className="text-slate-400 hover:text-slate-700"><X size={18} /></button>
      </div>
      {children}
    </div>
  </div>
);
