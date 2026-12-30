import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ChevronDown, ChevronRight, Download, Search, Upload } from 'lucide-react';
import { supabase } from '../../lib/supabase';
import { getTickets } from '../../services/storage';
import { Snapshot, parseVendorWorkbook } from './vendorParse';
import { Status, ViewRow, buildView, csvEscape, ticketNeeds } from './vendorLogic';

type Filter = 'active' | 'refill' | 'out';
const inr = (n: number) => `₹${Math.round(n).toLocaleString('en-IN')}`;
const q1 = (n: number) => (Math.round(n * 100) / 100).toLocaleString('en-IN');

const STATUS: Record<Status, { label: string; cls: string }> = {
  refill:   { label: 'Refill',       cls: 'bg-amber-100 text-amber-700 border-amber-200' },
  out:      { label: 'Out of stock', cls: 'bg-rose-100 text-rose-700 border-rose-200' },
  ok:       { label: 'OK',           cls: 'bg-emerald-100 text-emerald-700 border-emerald-200' },
  inactive: { label: 'Not used',     cls: 'bg-slate-100 text-slate-500 border-slate-200' },
};

export const InventoryPage: React.FC = () => {
  const [snap, setSnap] = useState<Snapshot | null>(null);
  const [load, setLoad] = useState<'loading' | 'ready' | 'error'>('loading');
  const [shared, setShared] = useState<'saved' | 'local' | 'setup'>('saved');
  const [msg, setMsg] = useState('');
  const [busy, setBusy] = useState(false);
  const [city, setCity] = useState('');
  const [filter, setFilter] = useState<Filter>('active');
  const [q, setQ] = useState('');
  const [open, setOpen] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const loadLatest = useCallback(async () => {
    if (!supabase) { setLoad('ready'); return; }
    const { data, error } = await supabase.from('spare_snapshots').select('data').order('uploaded_at', { ascending: false }).limit(1);
    if (error) {
      if (/does not exist|schema cache|relation/i.test(error.message)) setShared('setup');
      setLoad('ready'); return;
    }
    if (data?.[0]?.data) setSnap(data[0].data as Snapshot);
    setLoad('ready');
  }, []);
  useEffect(() => { void loadLatest(); }, [loadLatest]);

  const upload = async (file: File) => {
    setBusy(true); setMsg('');
    try {
      const { default: readXlsx } = await import('read-excel-file/universal-single-thread');
      const sheets = await readXlsx(file);
      const parsed = parseVendorWorkbook(sheets as never, file.name);
      setSnap(parsed); setCity(''); setOpen(null);
      if (!supabase) { setShared('local'); setMsg('Loaded for you only (database not configured).'); }
      else {
        const { error } = await supabase.from('spare_snapshots').insert({ file_name: file.name, data: parsed });
        if (error) { setShared(/does not exist|schema cache|relation/i.test(error.message) ? 'setup' : 'local'); setMsg('Loaded for you only — it could not be saved for everyone.'); }
        else { setShared('saved'); setMsg('Saved. Everyone now sees this snapshot.'); }
      }
    } catch (e) {
      setMsg(`Could not read that file: ${e instanceof Error ? e.message : 'unknown error'}`);
    }
    setBusy(false);
  };

  const view = useMemo(() => (snap ? buildView(snap, city) : []), [snap, city]);
  const tickets = useMemo(() => getTickets(), []);
  const needs = useMemo(() => (snap ? ticketNeeds(snap, tickets) : []), [snap, tickets]);

  const kpi = useMemo(() => view.reduce((a, r) => ({
    required: a.required + r.stock.required, inHand: a.inHand + r.stock.inHand, inTransit: a.inTransit + r.stock.inTransit,
    toAcquire: a.toAcquire + r.stock.toAcquire, refillQty: a.refillQty + r.stock.refill, refillValue: a.refillValue + r.refillValue,
    refillParts: a.refillParts + (r.stock.refill > 0 ? 1 : 0), out: a.out + (r.status === 'out' ? 1 : 0),
  }), { required: 0, inHand: 0, inTransit: 0, toAcquire: 0, refillQty: 0, refillValue: 0, refillParts: 0, out: 0 }), [view]);

  const rank: Record<Status, number> = { refill: 0, out: 1, ok: 2, inactive: 3 };
  const rows = view
    .filter(r => (filter === 'active' ? r.status !== 'inactive' : filter === 'refill' ? r.status === 'refill' : r.status === 'out'))
    .filter(r => { const s = q.trim().toLowerCase(); return !s || r.part.name.toLowerCase().includes(s) || r.part.code.toLowerCase().includes(s) || r.part.category.toLowerCase().includes(s); })
    .sort((a, b) => rank[a.status] - rank[b.status] || b.stock.refill - a.stock.refill || a.part.name.localeCompare(b.part.name));

  const exportRefill = () => {
    if (!snap) return;
    const lines: (string | number)[][] = [['City', 'Part code', 'Part', 'Category', 'Required', 'In hand', 'In transit', 'To acquire', 'Refill qty', 'Rate (INR)', 'Refill value (INR)']];
    for (const p of snap.parts) for (const [c, v] of Object.entries(p.byCity)) {
      if (v.refill > 0 && (!city || c === city)) lines.push([c, p.code, p.name, p.category, v.required, v.inHand, v.inTransit, v.toAcquire, v.refill, p.rate, v.refill * p.rate]);
    }
    if (lines.length === 1) { setMsg('Nothing needs refilling for this selection.'); return; }
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([lines.map(r => r.map(csvEscape).join(',')).join('\n')], { type: 'text/csv' }));
    a.download = `refill-list${city ? '-' + city.replace(/\W+/g, '-') : ''}.csv`; a.click(); URL.revokeObjectURL(a.href);
  };

  const FileInput = (
    <input ref={fileRef} type="file" accept=".xlsx" className="hidden"
      onChange={e => { const f = e.target.files?.[0]; if (f) void upload(f); e.target.value = ''; }} />
  );

  if (load === 'loading') return <div className="h-40 rounded-2xl bg-slate-100 animate-pulse" />;

  if (!snap) return (
    <div className="space-y-4 max-w-xl">
      {FileInput}
      <h1 className="text-xl font-bold text-slate-900">Spare Inventory</h1>
      <div className="rounded-2xl border border-dashed border-slate-300 bg-slate-50 px-6 py-10 text-center">
        <div className="text-sm font-semibold text-slate-700">No vendor inventory loaded yet</div>
        <p className="text-xs text-slate-500 mt-1 mb-4">Upload the vendor's "Exclusive Spare Inventory Dashboard" Excel file to see stock, requirement and refill needs by city.</p>
        <button onClick={() => fileRef.current?.click()} disabled={busy} className="inline-flex items-center gap-1.5 text-sm px-4 py-2 rounded-lg bg-blue-600 text-white hover:bg-blue-700 disabled:opacity-50">
          <Upload size={15} /> {busy ? 'Reading…' : 'Upload Excel file'}
        </button>
        {msg && <p className="text-xs text-rose-600 mt-3">{msg}</p>}
        {shared === 'setup' && <p className="text-[11px] text-slate-400 mt-3">To share uploads with your team, run supabase/spare_snapshots.sql once in Supabase.</p>}
      </div>
    </div>
  );

  const cities = snap.cities;
  const tile = (label: string, value: string, sub: string, tone: string) => (
    <div className={`rounded-xl border px-3 py-2 ${tone}`}>
      <div className="text-[10px] font-bold uppercase tracking-wider opacity-70">{label}</div>
      <div className="text-xl font-bold">{value}</div><div className="text-[11px] opacity-70">{sub}</div>
    </div>
  );

  return (
    <div className="space-y-4">
      {FileInput}
      <div className="flex flex-wrap items-center gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Spare Inventory</h1>
          <p className="text-xs text-slate-500">
            {snap.fileName} · loaded {new Date(snap.uploadedAt).toLocaleString([], { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })}
            {shared !== 'saved' && ' · only you can see this upload'}
          </p>
        </div>
        <div className="ml-auto flex flex-wrap gap-2">
          <select value={city} onChange={e => { setCity(e.target.value); setOpen(null); }} className="border border-slate-300 rounded-lg px-2 py-2 text-sm bg-white">
            <option value="">All cities</option>{cities.map(c => <option key={c} value={c}>{c}</option>)}
          </select>
          <button onClick={exportRefill} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg border border-slate-300 bg-white hover:bg-slate-50"><Download size={14} /> Refill list</button>
          <button onClick={() => fileRef.current?.click()} disabled={busy} className="flex items-center gap-1 text-xs px-3 py-2 rounded-lg bg-blue-600 text-white hover:bg-blue-700 disabled:opacity-50"><Upload size={14} /> {busy ? 'Reading…' : 'Upload new file'}</button>
        </div>
      </div>

      {msg && <div className="text-xs rounded-lg bg-blue-50 border border-blue-200 text-blue-700 px-3 py-2">{msg}</div>}
      {shared === 'setup' && <div className="text-xs rounded-lg bg-amber-50 border border-amber-200 text-amber-800 px-3 py-2">To share uploads with your team, run <code>supabase/spare_snapshots.sql</code> once in the Supabase SQL Editor. Until then each person must upload the file themselves.</div>}
      {snap.warnings.length > 0 && <div className="text-xs rounded-lg bg-amber-50 border border-amber-200 text-amber-800 px-3 py-2 space-y-0.5"><b>Check this file:</b>{snap.warnings.map(w => <div key={w}>{w}</div>)}</div>}

      <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-6 gap-2">
        {tile('Required', q1(kpi.required), 'target stock', 'bg-slate-50 text-slate-700 border-slate-200')}
        {tile('In hand', q1(kpi.inHand), `${q1(kpi.inTransit)} in transit`, 'bg-emerald-50 text-emerald-700 border-emerald-200')}
        {tile('To acquire', q1(kpi.toAcquire), 'still from plant', 'bg-blue-50 text-blue-700 border-blue-200')}
        {tile('Needs refill', q1(kpi.refillQty), `${kpi.refillParts} parts`, 'bg-amber-50 text-amber-700 border-amber-200')}
        {tile('Refill value', inr(kpi.refillValue), 'at billing rate', 'bg-amber-50 text-amber-700 border-amber-200')}
        {tile('Out of stock', String(kpi.out), 'parts needed, none in hand', 'bg-rose-50 text-rose-700 border-rose-200')}
      </div>

      {!city && snap.summary.length > 0 && (
        <div className="rounded-xl border border-slate-200 bg-white overflow-auto">
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500"><tr>
              <th className="text-left px-3 py-2">City</th><th className="text-right px-3 py-2">Vehicles</th><th className="text-right px-3 py-2">Required</th>
              <th className="text-right px-3 py-2">In hand</th><th className="text-left px-3 py-2 w-32">Coverage</th><th className="text-right px-3 py-2">To acquire</th><th className="text-right px-3 py-2">Refill qty</th></tr></thead>
            <tbody>{snap.summary.map(s => {
              const cov = s.required > 0 ? Math.min(100, Math.round((s.inHand / s.required) * 100)) : 0;
              return (
                <tr key={s.city} onClick={() => setCity(s.city)} className="border-t border-slate-100 hover:bg-blue-50/40 cursor-pointer">
                  <td className="px-3 py-1.5 font-medium text-slate-800">{s.city}</td><td className="px-3 py-1.5 text-right text-slate-500">{s.vehicles}</td>
                  <td className="px-3 py-1.5 text-right">{q1(s.required)}</td><td className="px-3 py-1.5 text-right font-semibold">{q1(s.inHand)}</td>
                  <td className="px-3 py-1.5"><div className="h-1.5 rounded-full bg-slate-100"><div className="h-full rounded-full" style={{ width: `${cov}%`, background: cov >= 60 ? '#16a34a' : cov >= 30 ? '#d97706' : '#dc2626' }} /></div></td>
                  <td className="px-3 py-1.5 text-right">{q1(s.toAcquire)}</td>
                  <td className="px-3 py-1.5 text-right">{s.refillQty > 0 ? <b className="text-amber-700">{s.refillQty}</b> : <span className="text-slate-300">0</span>}</td>
                </tr>);
            })}</tbody>
          </table>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2">
        {([['active', 'In use'], ['refill', 'Needs refill'], ['out', 'Out of stock']] as [Filter, string][]).map(([f, l]) => (
          <button key={f} onClick={() => setFilter(f)} className={`text-xs px-3 py-1.5 rounded-full border ${filter === f ? 'bg-slate-800 text-white border-slate-800' : 'bg-white border-slate-300 text-slate-600'}`}>{l}</button>
        ))}
        <div className="relative ml-auto">
          <Search size={14} className="absolute left-2.5 top-2.5 text-slate-400" />
          <input value={q} onChange={e => setQ(e.target.value)} placeholder="Search part, code or category" className="pl-8 pr-3 py-2 text-sm border border-slate-300 rounded-lg w-64 bg-white" />
        </div>
      </div>

      <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[560px]">
        <table className="w-full text-sm">
          <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500 z-10"><tr>
            <th className="px-2 py-2 w-6" /><th className="text-left px-3 py-2">Part {city && <span className="normal-case text-slate-400">· {city}</span>}</th><th className="text-left px-3 py-2">Status</th>
            <th className="text-right px-3 py-2">Required</th><th className="text-right px-3 py-2">In hand</th><th className="text-right px-3 py-2">In transit</th>
            <th className="text-right px-3 py-2">To acquire</th><th className="text-right px-3 py-2">Refill</th></tr></thead>
          <tbody>
            {rows.length === 0 && <tr><td colSpan={8} className="text-center text-slate-400 py-8">No parts match.</td></tr>}
            {rows.map((r: ViewRow) => {
              const isOpen = open === r.part.code;
              return (
                <React.Fragment key={r.part.code}>
                  <tr className="border-t border-slate-100 hover:bg-slate-50 cursor-pointer" onClick={() => setOpen(isOpen ? null : r.part.code)}>
                    <td className="px-2 text-slate-400">{isOpen ? <ChevronDown size={14} /> : <ChevronRight size={14} />}</td>
                    <td className="px-3 py-2"><div className="font-medium text-slate-900">{r.part.name}</div><div className="text-xs text-slate-400">{r.part.code} · {r.part.category}</div></td>
                    <td className="px-3 py-2"><span className={`text-[11px] font-semibold px-2 py-0.5 rounded-full border ${STATUS[r.status].cls}`}>{STATUS[r.status].label}</span></td>
                    <td className="px-3 py-2 text-right">{q1(r.stock.required)}</td><td className="px-3 py-2 text-right font-semibold">{q1(r.stock.inHand)}</td>
                    <td className="px-3 py-2 text-right text-slate-500">{r.stock.inTransit || '—'}</td><td className="px-3 py-2 text-right">{r.stock.toAcquire || '—'}</td>
                    <td className="px-3 py-2 text-right">{r.stock.refill > 0 ? <b className="text-amber-700">{r.stock.refill}</b> : <span className="text-slate-300">—</span>}</td>
                  </tr>
                  {isOpen && (
                    <tr className="bg-slate-50/70"><td colSpan={8} className="px-6 py-3">
                      <div className="text-[10px] font-bold uppercase tracking-wider text-slate-400 mb-1">By city · rate {inr(r.part.rate)}{r.stock.refill > 0 ? ` · refill value ${inr(r.refillValue)}` : ''}</div>
                      <div className="flex flex-wrap gap-2">
                        {Object.entries(r.part.byCity).filter(([, v]) => v.required || v.inHand || v.refill || v.inTransit || v.toAcquire).map(([c, v]) => (
                          <span key={c} className={`text-xs rounded-lg border px-2 py-1 ${v.refill > 0 ? 'bg-amber-50 border-amber-200' : 'bg-white border-slate-200'}`}>
                            <b>{c}</b>: {q1(v.inHand)} of {q1(v.required)}{v.refill > 0 ? ` · refill ${v.refill}` : ''}
                          </span>))}
                      </div>
                    </td></tr>
                  )}
                </React.Fragment>);
            })}
          </tbody>
        </table>
      </div>

      <div className="space-y-2">
        <h2 className="text-sm font-bold text-slate-800">Open tickets vs stock</h2>
        {needs.length === 0 ? (
          <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 py-6 text-center text-xs text-slate-500">No open tickets list an affected spare.</div>
        ) : (
          <div className="rounded-xl border border-slate-200 bg-white overflow-auto max-h-[360px]">
            <table className="w-full text-sm">
              <thead className="sticky top-0 bg-slate-50 text-[10px] uppercase tracking-wider text-slate-500"><tr>
                <th className="text-left px-3 py-2">Ticket</th><th className="text-left px-3 py-2">Centre · city</th><th className="text-left px-3 py-2">Spare needed</th><th className="text-left px-3 py-2">Stock</th></tr></thead>
              <tbody>{needs.map((n, i) => (
                <tr key={i} className="border-t border-slate-100 align-top">
                  <td className="px-3 py-1.5"><span className="font-mono text-xs">{n.ticket.ticketId}</span><div className="text-[11px] text-slate-400">{n.ticket.vehicleNumber}</div></td>
                  <td className="px-3 py-1.5">{n.ticket.centerName}<div className="text-[11px] text-slate-400">{n.city ?? 'City not matched'}</div></td>
                  <td className="px-3 py-1.5">{n.spare}</td>
                  <td className="px-3 py-1.5 text-xs">
                    {n.verdict === 'nomatch' && <span className="text-slate-400">Not in vendor list</span>}
                    {n.verdict === 'none' && <span className="text-rose-600 font-semibold">None in stock in any city</span>}
                    {n.matched.map(m => (
                      <div key={m.part.code} className={m.here > 0 ? 'text-emerald-700' : 'text-slate-600'}>
                        {m.part.name}: <b>{q1(m.here)}</b> {n.city ? `in ${n.city}` : ''}
                        {m.here <= 0 && m.elsewhere.length > 0 && <span className="text-amber-700"> · elsewhere: {m.elsewhere.map(e => `${e.city} ${q1(e.qty)}`).join(', ')}</span>}
                      </div>))}
                  </td>
                </tr>))}</tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
